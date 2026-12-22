package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;
import org.junit.jupiter.api.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReservationServiceCheckOutTest {

    RoomRepository rooms = mock(RoomRepository.class);
    GuestRepository guests = mock(GuestRepository.class);
    ReservationRepository reservations = mock(ReservationRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    EventRepository events = mock(EventRepository.class);

    AuditLog audit;
    RoomService roomService;
    GuestService guestService;
    PaymentService paymentService;
    PricingCalculator pricing = new PricingCalculator();
    ReservationService manager;

    Room room;
    Guest guest;

    @BeforeEach
    void setup() {
        audit = new AuditLog(events);
        roomService = new RoomService(rooms, audit);
        guestService = new GuestService(guests, audit);
        paymentService = new PaymentService(payments, reservations, audit);
        manager = new ReservationService(roomService, guestService, reservations, paymentService, audit, pricing);

        room = new Room("102", RoomType.DOUBLE, 2, new BigDecimal("100"));
        guest = new Guest("Maria", "Doe", "maria@example.com", "6900000000", "Greece", "AA123");
        when(reservations.save(any())).thenAnswer(x -> x.getArgument(0));
        when(payments.save(any())).thenAnswer(x -> x.getArgument(0));
    }

    @Test
    void checkoutCollectsTheOutstandingBalanceIncludingExtraCharges() {
        Reservation r = checkedIn("0");

        manager.checkOut(5L, new ExtraCharges(new BigDecimal("10"), BigDecimal.ZERO, BigDecimal.ZERO), "CARD", "OUT-1", "test", false);

        assertEquals(ReservationStatus.CHECKED_OUT, r.getStatus());
        assertEquals(0, r.getTotalAmount().compareTo(new BigDecimal("210")));
        assertEquals(0, r.getPaidAmount().compareTo(new BigDecimal("210")));
        assertEquals(PaymentStatus.PAID, r.getPaymentStatus());
        assertNotNull(r.getActualCheckOut());
        verify(payments).save(any(Payment.class));
    }

    @Test
    void checkoutOfFullyPaidStayTakesNoPayment() {
        Reservation r = checkedIn("200");

        manager.checkOut(5L, new ExtraCharges(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO), "CARD", "OUT-1", "test", false);

        assertEquals(ReservationStatus.CHECKED_OUT, r.getStatus());
        verify(payments, never()).save(any());
    }

    @Test
    void checkoutAwardsOneLoyaltyPointPerFullTenEuroAndCountsTheStay() {
        checkedIn("200");

        manager.checkOut(5L, new ExtraCharges(new BigDecimal("9"), BigDecimal.ZERO, BigDecimal.ZERO), "CARD", "OUT-1", "test", false);

        assertEquals(1, guest.getStays());
        assertEquals(20, guest.getLoyaltyPoints());
    }

    @Test
    void checkoutAddsToExistingLoyaltyPointsAndStays() {
        guest.setStays(3);
        guest.setLoyaltyPoints(50);
        checkedIn("200");

        manager.checkOut(5L, new ExtraCharges(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO), "CARD", "OUT-1", "test", false);

        assertEquals(4, guest.getStays());
        assertEquals(70, guest.getLoyaltyPoints());
    }

    @Test
    void checkoutMarksRoomAsNeedingCleaning() {
        checkedIn("200");

        manager.checkOut(5L, new ExtraCharges(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO), "CARD", "OUT-1", "test", false);

        assertFalse(room.isClean());
        verify(rooms).save(room);
    }

    @Test
    void checkoutQueuesInvoiceEmailOnlyWhenRequested() {
        checkedIn("0");
        manager.checkOut(5L, new ExtraCharges(new BigDecimal("10"), BigDecimal.ZERO, BigDecimal.ZERO), "CARD", "OUT-1", "test", true);

        assertEquals(1, audit.queuedEmails().size());
        assertTrue(audit.queuedEmails().get(0).contains("SUBJECT=Invoice RSV-X"));
        assertTrue(audit.queuedEmails().get(0).contains("Total EUR 210, paid EUR 210"));
    }

    @Test
    void checkoutWithoutInvoiceQueuesNoEmail() {
        checkedIn("200");

        manager.checkOut(5L, new ExtraCharges(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO), "CARD", "OUT-1", "test", false);

        assertTrue(audit.queuedEmails().isEmpty());
    }

    @Test
    void negativeOrMissingChargesAreRejectedAndChangeNothing() {
        Reservation r = checkedIn("200");

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> manager.checkOut(5L, new ExtraCharges(new BigDecimal("-1"), BigDecimal.ZERO, BigDecimal.ZERO), "CARD", "OUT-1", "test", false));
        assertTrue(e.getMessage().contains("Charges cannot be negative"));
        assertThrows(IllegalArgumentException.class,
                () -> manager.checkOut(5L, new ExtraCharges(BigDecimal.ZERO, null, BigDecimal.ZERO), "CARD", "OUT-1", "test", false));
        assertThrows(IllegalArgumentException.class, () -> manager.checkOut(5L, new ExtraCharges(BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("-5")), "CARD", "OUT-1", "test", false));

        assertEquals(ReservationStatus.CHECKED_IN, r.getStatus());
        assertEquals(0, r.getTotalAmount().compareTo(new BigDecimal("200")));
        assertEquals(0, guest.getStays());
        verify(payments, never()).save(any());
    }

    @Test
    void onlyCheckedInReservationsCanCheckOut() {
        Reservation r = checkedIn("200");
        r.setStatus(ReservationStatus.CONFIRMED);

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> manager.checkOut(5L, new ExtraCharges(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO), "CARD", "OUT-1", "test", false));
        assertTrue(e.getMessage().contains("Only checked-in"));
    }

    /** A checked-in reservation with a total of 200 and the given amount already paid, registered as id 5. */
    private Reservation checkedIn(String paid) {
        Reservation r = new Reservation();
        r.setGuest(guest);
        r.setRoom(room);
        r.setCode("RSV-X");
        r.setStatus(ReservationStatus.CHECKED_IN);
        r.setPaymentStatus(PaymentStatus.UNPAID);
        r.setPaidAmount(new BigDecimal(paid));
        r.setTotalAmount(new BigDecimal("200"));
        r.setRoomAmount(new BigDecimal("200"));
        r.setCheckInDate(LocalDate.now().minusDays(2));
        r.setCheckOutDate(LocalDate.now());
        when(reservations.findById(5L)).thenReturn(Optional.of(r));
        return r;
    }

}