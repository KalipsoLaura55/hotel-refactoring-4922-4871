package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;
import org.junit.jupiter.api.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CancellationServiceTest {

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
    ReservationService reservationService;
    CancellationService cancellationService;

    Room room;
    Guest guest;

    @BeforeEach
    void setup() {
        audit = new AuditLog(events);
        roomService = new RoomService(rooms, audit);
        guestService = new GuestService(guests, audit);
        paymentService = new PaymentService(payments, reservations, audit);
        reservationService = new ReservationService(reservations, roomService, guestService, paymentService, audit, pricing);
        cancellationService = new CancellationService(reservationService, reservations, paymentService, audit);

        room = new Room("102", RoomType.DOUBLE, 2, new BigDecimal("100"));
        guest = new Guest("Maria", "Doe", "maria@example.com", "6900000000", "Greece", "AA123");
        when(reservations.save(any())).thenAnswer(x -> x.getArgument(0));
        when(payments.save(any())).thenAnswer(x -> x.getArgument(0));
    }



    @Test
    void cancellingSevenOrMoreDaysAheadIsFreeAndRefundsEverything() {
        Reservation r = cancellable(10, "250");

        cancellationService.cancelReservation(5L, "changed plans", false, true, "test", false);

        assertEquals(ReservationStatus.CANCELLED, r.getStatus());
        assertEquals(0, r.getPaidAmount().compareTo(BigDecimal.ZERO));
        assertEquals(PaymentStatus.REFUNDED, r.getPaymentStatus());
        verify(payments).save(any(Payment.class));
        verify(events).save(any(HotelEvent.class));
    }

    @Test
    void exactlySevenDaysAheadIsStillFree() {
        cancellable(7, "250");

        cancellationService.cancelReservation(5L, "changed plans", false, true, "test", true);

        assertTrue(audit.queuedEmails().get(0).contains("fee EUR 0, refund EUR 250"));
    }

    @Test
    void exactlyThreeDaysAheadChargesOneAverageNight() {
        cancellable(3, "250");

        cancellationService.cancelReservation(5L, "changed plans", false, true, "test", true);

        assertTrue(audit.queuedEmails().get(0).contains("fee EUR 100.00, refund EUR 150.00"));
    }

    @Test
    void fiveDaysAheadChargesOneAverageNightAndRefundsTheRest() {
        Reservation r = cancellable(5, "250");

        cancellationService.cancelReservation(5L, "changed plans", false, true, "test", true);

        assertEquals(0, r.getPaidAmount().compareTo(new BigDecimal("100")));
        assertEquals(1, audit.queuedEmails().size());
        assertTrue(audit.queuedEmails().get(0).contains("fee EUR 100.00, refund EUR 150.00"));
    }

    @Test
    void twoDaysAheadChargesHalfTheTotal() {
        Reservation r = cancellable(2, "250");

        cancellationService.cancelReservation(5L, "changed plans", false, true, "test", false);

        assertEquals(0, r.getPaidAmount().compareTo(new BigDecimal("125")));
        assertEquals(PaymentStatus.REFUNDED, r.getPaymentStatus());
    }

    @Test
    void cancellingOnArrivalDayKeepsEverythingPaid() {
        Reservation r = cancellable(0, "250");

        cancellationService.cancelReservation(5L, "changed plans", false, true, "test", false);

        assertEquals(ReservationStatus.CANCELLED, r.getStatus());
        assertEquals(0, r.getPaidAmount().compareTo(new BigDecimal("250")));
        assertEquals(PaymentStatus.PAID, r.getPaymentStatus());
        verify(payments, never()).save(any());
    }

    @Test
    void waivedFeeRefundsEverythingEvenOnArrivalDay() {
        Reservation r = cancellable(0, "250");

        cancellationService.cancelReservation(5L, "changed plans", true, true, "test", false);

        assertEquals(0, r.getPaidAmount().compareTo(BigDecimal.ZERO));
        assertEquals(PaymentStatus.REFUNDED, r.getPaymentStatus());
    }

    @Test
    void refundIsSkippedWhenNotRequested() {
        Reservation r = cancellable(10, "250");

        cancellationService.cancelReservation(5L, "changed plans", false, false, "test", false);

        assertEquals(ReservationStatus.CANCELLED, r.getStatus());
        assertEquals(0, r.getPaidAmount().compareTo(new BigDecimal("250")));
        verify(payments, never()).save(any());
    }

    @Test
    void nothingIsRefundedWhenFeeExceedsAmountPaid() {
        Reservation r = cancellable(2, "100");

        cancellationService.cancelReservation(5L, "changed plans", false, true, "test", false);

        assertEquals(0, r.getPaidAmount().compareTo(new BigDecimal("100")));
        verify(payments, never()).save(any());
    }

    @Test
    void nothingIsRefundedWhenNothingWasPaid() {
        Reservation r = cancellable(10, "0");

        cancellationService.cancelReservation(5L, "changed plans", false, true, "test", false);

        assertEquals(ReservationStatus.CANCELLED, r.getStatus());
        verify(payments, never()).save(any());
    }

    @Test
    void alreadyCancelledReservationCannotBeCancelledAgain() {
        Reservation r = cancellable(10, "250");
        r.setStatus(ReservationStatus.CANCELLED);

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> cancellationService.cancelReservation(5L, "changed plans", false, true, "test", false));
        assertTrue(e.getMessage().contains("already cancelled"));
    }

    @Test
    void cannotCancelCheckedInStay() {
        Reservation r = reservation(ReservationStatus.CHECKED_IN, new BigDecimal("200"));
        when(reservations.findById(5L)).thenReturn(Optional.of(r));
        assertThrows(IllegalStateException.class,
                () -> cancellationService.cancelReservation(5L, "changed plans", false, true, "test", false));
    }

    @Test
    void cancellationRequiresMeaningfulReason() {
        Reservation r = reservation(ReservationStatus.CONFIRMED, new BigDecimal("200"));
        when(reservations.findById(5L)).thenReturn(Optional.of(r));
        assertThrows(IllegalArgumentException.class,
                () -> cancellationService.cancelReservation(5L, "no", false, true, "test", false));

    }

    @Test
    void reasonNeedsAtLeastFiveCharactersAfterTrimming() {
        Reservation r = cancellable(10, "250");

        for (String tooShort : new String[] { null, "", "no", "  abcd  " }) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> cancellationService.cancelReservation(5L, tooShort, false, true, "test", false));
            assertTrue(e.getMessage().contains("at least 5 characters"));
        }
        assertEquals(ReservationStatus.CONFIRMED, r.getStatus());
        verify(reservations, never()).save(any());
    }

    // ----- helpers -----

    private Reservation reservation(ReservationStatus status, BigDecimal total) {
        Reservation r = new Reservation();
        r.setGuest(guest);
        r.setRoom(room);
        r.setCode("RSV-X");
        r.setStatus(status);
        r.setPaymentStatus(PaymentStatus.UNPAID);
        r.setPaidAmount(BigDecimal.ZERO);
        r.setTotalAmount(total);
        r.setRoomAmount(total);
        r.setCheckInDate(LocalDate.now().plusDays(10));
        r.setCheckOutDate(LocalDate.now().plusDays(12));
        return r;

    }

    private Reservation cancellable(int daysUntilArrival, String paid) {
        Reservation r = new Reservation();
        r.setGuest(guest);
        r.setRoom(room);
        r.setCode("RSV-X");
        r.setStatus(ReservationStatus.CONFIRMED);
        r.setPaymentStatus(PaymentStatus.PAID);
        r.setPaidAmount(new BigDecimal(paid));
        r.setTotalAmount(new BigDecimal("250"));
        r.setRoomAmount(new BigDecimal("200"));
        r.setCheckInDate(LocalDate.now().plusDays(daysUntilArrival));
        r.setCheckOutDate(LocalDate.now().plusDays(daysUntilArrival + 2L));
        when(reservations.findById(5L)).thenReturn(Optional.of(r));
        return r;
    }

}