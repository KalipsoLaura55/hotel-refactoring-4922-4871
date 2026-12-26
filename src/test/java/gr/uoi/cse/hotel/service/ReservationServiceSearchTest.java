package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;
import org.junit.jupiter.api.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReservationServiceSearchTest {

    ReservationRepository reservations = mock(ReservationRepository.class);
    ReservationService reservationService;

    @BeforeEach
    void setup() {
        reservationService = new ReservationService(reservations, mock(RoomService.class), mock(GuestService.class),
                mock(PaymentService.class), mock(AuditLog.class), new PricingCalculator());

        Guest maria = new Guest("Maria", "Doe", "maria@example.com", null, "Greece", null);
        Guest john = new Guest("John", "Smith", "john@example.com", null, "UK", null);
        Guest lopez = new Guest("Maria", "Lopez", "maria.l@example.com", null, "Spain", null);
        Room r101 = new Room("101", RoomType.DOUBLE, 2, new BigDecimal("100"));
        Room r202 = new Room("202", RoomType.DOUBLE, 2, new BigDecimal("100"));

        when(reservations.findAllByOrderByCheckInDateDesc())
                .thenReturn(List.of(
                        reservation("RSV-A", maria, r101, ReservationStatus.CONFIRMED, PaymentStatus.PAID, "DIRECT",
                                LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 12)),
                        reservation("RSV-B", john, r202, ReservationStatus.CANCELLED, PaymentStatus.UNPAID, "PHONE",
                                LocalDate.of(2027, 1, 20), LocalDate.of(2027, 1, 22)),
                        reservation("RSV-C", lopez, r202, ReservationStatus.CHECKED_IN, PaymentStatus.PARTIALLY_PAID,
                                "BOOKING_SITE", LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 5)),
                        reservation("RSV-D", john, r101, ReservationStatus.PENDING, PaymentStatus.UNPAID, "DIRECT",
                                LocalDate.of(2027, 2, 10), LocalDate.of(2027, 2, 12))));
    }

    @Test
    void noFiltersReturnsEverythingInRepositoryOrder() {
        assertEquals(List.of("RSV-A", "RSV-B", "RSV-C", "RSV-D"),
                codes(search(null, "ALL", null, null, "ALL", false)));
    }

    @Test
    void blankCriteriaAreTreatedAsNoFilter() {
        assertEquals(List.of("RSV-A", "RSV-B", "RSV-C", "RSV-D"),
                codes(search("   ", "", null, null, " ", false)));
    }

    @Test
    void queryMatchesCodeIgnoringCase() {
        assertEquals(List.of("RSV-B"), codes(search("rsv-b", "ALL", null, null, "ALL", false)));
    }

    @Test
    void queryMatchesGuestName() {
        assertEquals(List.of("RSV-C"), codes(search("lopez", "ALL", null, null, "ALL", false)));
    }

    @Test
    void queryMatchesGuestEmail() {
        assertEquals(List.of("RSV-B", "RSV-D"),
                codes(search("john@", "ALL", null, null, "ALL", false)));
    }

    @Test
    void queryMatchesRoomNumber() {
        assertEquals(List.of("RSV-B", "RSV-C"),
                codes(search("202", "ALL", null, null, "ALL", false)));
    }

    @Test
    void queryIsTrimmed() {
        assertEquals(List.of("RSV-B"), codes(search("  RSV-B  ", "ALL", null, null, "ALL", false)));
    }

    @Test
    void statusFilterKeepsOnlyThatStatus() {
        assertEquals(List.of("RSV-A"), codes(search(null, "CONFIRMED", null, null, "ALL", false)));
    }

    @Test
    void unknownStatusIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> search(null, "NOPE", null, null, "ALL", false));
    }

    @Test
    void fromDateKeepsStaysEndingOnOrAfterIt() {
        assertEquals(List.of("RSV-B", "RSV-C", "RSV-D"),
                codes(search(null, "ALL", LocalDate.of(2027, 1, 22), null, "ALL", false)));
    }

    @Test
    void toDateKeepsStaysStartingOnOrBeforeIt() {
        assertEquals(List.of("RSV-A", "RSV-B"),
                codes(search(null, "ALL", null, LocalDate.of(2027, 1, 20), "ALL", false)));
    }

    @Test
    void dateRangeKeepsStaysOverlappingIt() {
        assertEquals(List.of("RSV-A", "RSV-B"), codes(search(null, "ALL",
                LocalDate.of(2027, 1, 11), LocalDate.of(2027, 1, 21), "ALL", false)));
    }

    @Test
    void sourceFilterIgnoresCase() {
        assertEquals(List.of("RSV-B"), codes(search(null, "ALL", null, null, "phone", false)));
    }

    @Test
    void unpaidOnlyExcludesPaidAndCancelledReservations() {
        assertEquals(List.of("RSV-C", "RSV-D"),
                codes(search(null, "ALL", null, null, "ALL", true)));
    }

    @Test
    void filtersCombine() {
        assertEquals(List.of("RSV-C"), codes(search("maria", "ALL", null, null, "ALL", true)));
        assertEquals(List.of("RSV-D"), codes(search("john", "PENDING", null, null, "DIRECT", true)));
    }

    @Test
    void noMatchReturnsEmptyList() {
        assertTrue(search("nobody", "ALL", null, null, "ALL", false).isEmpty());
    }

    private List<Reservation> search(String query, String status, LocalDate from, LocalDate to, String source,
                                     boolean unpaidOnly) {
        return reservationService.searchReservations(new ReservationFilter(query, status, from, to, source, unpaidOnly));
    }

    private static List<String> codes(List<Reservation> result) {
        return result.stream().map(Reservation::getCode).toList();
    }

    private static Reservation reservation(String code, Guest guest, Room room, ReservationStatus status,
                                           PaymentStatus paymentStatus, String source, LocalDate checkIn, LocalDate checkOut) {
        Reservation r = new Reservation();
        r.setCode(code);
        r.setGuest(guest);
        r.setRoom(room);
        r.setStatus(status);
        r.setPaymentStatus(paymentStatus);
        r.setSource(source);
        r.setCheckInDate(checkIn);
        r.setCheckOutDate(checkOut);
        return r;
    }

}