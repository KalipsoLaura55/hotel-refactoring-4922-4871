package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;
import org.junit.jupiter.api.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

public class ReservationServiceTest {

    RoomRepository rooms = mock(RoomRepository.class);
    GuestRepository guests = mock(GuestRepository.class);
    ReservationRepository reservations = mock(ReservationRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    EventRepository events = mock(EventRepository.class);

    AuditLog audit;
    ReservationService reservationService;
    RoomService roomService;
    GuestService guestService;
    PaymentService paymentService;
    PricingCalculator pricing = new PricingCalculator();

    Room room;
    Guest guest;

    @BeforeEach
    void setup(){
        audit = new AuditLog(events);
        roomService = new RoomService(rooms, audit);
        guestService = new GuestService(guests, audit);
        paymentService = new PaymentService(payments, reservations, audit);
        reservationService = new ReservationService(reservations, roomService,
                guestService, paymentService, audit, pricing);

        room = new Room("102", RoomType.DOUBLE, 2, new BigDecimal("100"));
        guest = new Guest("Maria", "Doe", "maria@example.com", "6900000000", "Greece", "AA123");
        when(rooms.findById(1L)).thenReturn(Optional.of(room));
        when(guests.findById(1L)).thenReturn(Optional.of(guest));
        when(reservations.overlapping(anyLong(), any(), any())).thenReturn(List.of());
        when(reservations.save(any())).thenAnswer(x -> x.getArgument(0));
    }

    // ----- quoteReservation -----

    @Test
    void rejectsDepartureBeforeArrival() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> quote(date(1,4), date(1,3),
                1, 0, false, false));
        assertTrue(e.getMessage().contains("Check-out"));
    }

    @Test
    void rejectsCapacityOverflow() {
        assertThrows(IllegalArgumentException.class, () -> quote(date(1, 4), date(1, 6),
                2, 1, false, false));
    }

    @Test
    void calculatesTwoOrdinaryWeekNights() {
        assertEquals(new BigDecimal("200.00"), quote(date(2, 1), date(2, 3),
                1, 0, false, false));
    }

    @Test
    void addsBreakfastPerPersonPerNight() {
        assertEquals(new BigDecimal("248.00"), quote(date(2, 1), date(2, 3),
                2, 0, true, false));
    }

    @Test
    void appliesVipDiscountToRoomAndExtras() {
        assertEquals(new BigDecimal("201.60"), quote(date(2, 1), date(2, 3),
                1, 0, true, true));
    }

    @Test
    void includesFridayWeekendSurcharge() {
        assertEquals(new BigDecimal("115.00"), quote(date(2, 5), date(2, 6),
                1, 0, false, false));
    }

    // ----- createReservation -----

    @Test
    void detectsOverlappingReservation() {
        when(reservations.overlapping(anyLong(), any(), any())).thenReturn(List.of(new Reservation()));
        assertThrows(IllegalStateException.class, () -> create(stayFrom(5, 2, null), false));
    }

    @Test
    void createsPendingReservationWithoutDeposit() {
        Reservation result = create(stayFrom(30, 2, "quiet"), true);
        assertEquals(ReservationStatus.PENDING, result.getStatus());
        assertEquals(PaymentStatus.UNPAID, result.getPaymentStatus());
        assertEquals(BigDecimal.ZERO, result.getPaidAmount());
        assertEquals(1, audit.queuedEmails().size());
        verify(events).save(any(HotelEvent.class));

    }

    // ----- helpers -----
    private BigDecimal quote(LocalDate checkIn, LocalDate checkOut, int adults, int children,
                             boolean breakfast, boolean vip){
        return reservationService.quoteReservation(StayDetails.forQuote(1L, checkIn, checkOut, adults, children,
                breakfast, false, false, null), vip);
    }

    private static LocalDate date(int month, int day){
        return LocalDate.of(2027, month, day);
    }

    private Reservation create(StayDetails stay, boolean sendConfirmation) {
        return reservationService.createReservation(1L, stay, BigDecimal.ZERO, "CARD", "test", sendConfirmation);
    }

    private StayDetails stayFrom(int daysAhead, int nights, String specialRequests) {
        LocalDate arrival = LocalDate.now().plusDays(daysAhead);
        return new StayDetails(1L, arrival, arrival.plusDays(nights), 1, 0, false, false,
                false, specialRequests, "DIRECT", null);
    }
}
