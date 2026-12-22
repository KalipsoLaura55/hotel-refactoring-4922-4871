package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;
import org.junit.jupiter.api.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReservationServiceCheckInTest {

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
    }

    @Test
    void checkInMarksStayStartedAndStoresTrimmedDocument() {
        Reservation r = arrivingToday(ReservationStatus.CONFIRMED);

        Reservation result = manager.checkIn(5L, new CheckInDetails(2, 0, "  P1234567  ", true, "late arrival"), "test", false);

        assertEquals(ReservationStatus.CHECKED_IN, result.getStatus());
        assertEquals(2, result.getAdults());
        assertEquals(0, result.getChildren());
        assertNotNull(result.getActualCheckIn());
        assertEquals("P1234567", guest.getDocumentNumber());
        verify(events).save(any(HotelEvent.class));
    }

    @Test
    void checkInMarksRoomAsNeedingCleaning() {
        arrivingToday(ReservationStatus.CONFIRMED);

        manager.checkIn(5L, new CheckInDetails(1, 0, "P1234567", true, null), "test", false);

        assertFalse(room.isClean());
        verify(rooms).save(room);
    }

    @Test
    void checkInQueuesWelcomeEmailOnlyWhenRequested() {
        arrivingToday(ReservationStatus.CONFIRMED);

        manager.checkIn(5L, new CheckInDetails(1, 0, "P1234567", true, null), "test", true);

        assertEquals(1, audit.queuedEmails().size());
        assertTrue(audit.queuedEmails().get(0).contains("Room 102"));
    }

    @Test
    void checkInWithoutWelcomeQueuesNoEmail() {
        arrivingToday(ReservationStatus.CONFIRMED);

        manager.checkIn(5L, new CheckInDetails(1, 0, "P1234567", true, null), "test", false);

        assertTrue(audit.queuedEmails().isEmpty());
    }

    @Test
    void checkInRejectsMissingOrShortDocumentAndChangesNothing() {
        Reservation r = arrivingToday(ReservationStatus.CONFIRMED);

        IllegalArgumentException tooShort = assertThrows(IllegalArgumentException.class,
                () -> manager.checkIn(5L, new CheckInDetails(1, 0, "1234", true, null), "test", false));
        assertTrue(tooShort.getMessage().contains("Identity document"));
        assertThrows(IllegalArgumentException.class, () -> manager.checkIn(5L, new CheckInDetails(1, 0, null, true, null), "test", false));
        assertThrows(IllegalArgumentException.class,
                () -> manager.checkIn(5L, new CheckInDetails(1, 0, "    ", true, null), "test", false));

        assertEquals(ReservationStatus.CONFIRMED, r.getStatus());
        assertEquals("AA123", guest.getDocumentNumber());
        verify(reservations, never()).save(any());
    }

    @Test
    void checkInRejectsReservationThatIsNotConfirmed() {
        arrivingToday(ReservationStatus.PENDING);

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> manager.checkIn(5L, new CheckInDetails(1, 0, "P1234567", true, null), "test", false));
        assertTrue(e.getMessage().contains("confirmed"));
    }

    @Test
    void checkInRejectsDatesOtherThanArrivalDate() {
        Reservation r = arrivingToday(ReservationStatus.CONFIRMED);
        r.setCheckInDate(LocalDate.now().plusDays(1));

        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> manager.checkIn(5L, new CheckInDetails(1, 0, "P1234567", true, null), "test", false));
        assertTrue(e.getMessage().contains("arrival date"));
    }

    @Test
    void checkInRejectsZeroAdultsAndRoomCapacityOverflow() {
        arrivingToday(ReservationStatus.CONFIRMED);

        assertThrows(IllegalArgumentException.class,
                () -> manager.checkIn(5L, new CheckInDetails(0, 0, "P1234567", true, null), "test", false));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> manager.checkIn(5L, new CheckInDetails(2, 1, "P1234567", true, null), "test", false));
        assertTrue(e.getMessage().contains("guest count"));
    }

    @Test
    void checkInRequiresRoomToBeInspected() {
        arrivingToday(ReservationStatus.CONFIRMED);

        assertThrows(IllegalStateException.class,
                () -> manager.checkIn(5L, new CheckInDetails(1, 0, "P1234567", false, null), "test", false));
    }

    @Test
    void checkInRejectsRoomThatIsNotClean() {
        arrivingToday(ReservationStatus.CONFIRMED);
        room.setClean(false);

        assertThrows(IllegalStateException.class,
                () -> manager.checkIn(5L, new CheckInDetails(1, 0, "P1234567", true, null), "test", false));
    }

    /** A reservation whose arrival date is today, registered with the mocked repository as id 5. */
    private Reservation arrivingToday(ReservationStatus status) {
        Reservation r = new Reservation();
        r.setGuest(guest);
        r.setRoom(room);
        r.setCode("RSV-X");
        r.setStatus(status);
        r.setPaymentStatus(PaymentStatus.UNPAID);
        r.setPaidAmount(BigDecimal.ZERO);
        r.setTotalAmount(new BigDecimal("200"));
        r.setRoomAmount(new BigDecimal("200"));
        r.setCheckInDate(LocalDate.now());
        r.setCheckOutDate(LocalDate.now().plusDays(2));
        when(reservations.findById(5L)).thenReturn(Optional.of(r));
        return r;
    }

}