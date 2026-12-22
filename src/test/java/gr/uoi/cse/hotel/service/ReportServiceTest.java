package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;
import org.junit.jupiter.api.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReportServiceTest {

    ReservationRepository reservations = mock(ReservationRepository.class);
    EventRepository events = mock(EventRepository.class);
    ReportService service;

    @BeforeEach
    void setup() {
        service = new ReportService(reservations, new AuditLog(events));

        Room r101 = new Room("101", RoomType.DOUBLE, 2, new BigDecimal("100"));
        Room r202 = new Room("202", RoomType.DOUBLE, 2, new BigDecimal("100"));
        Room r303 = new Room("303", RoomType.DOUBLE, 2, new BigDecimal("100"));
        Guest doe = new Guest("Maria", "Doe", "doe@example.com", null, "Greece", null);
        Guest smith = new Guest("John", "Smith", "smith@example.com", null, "UK", null);
        Guest lopez = new Guest("Maria", "Lopez", "lopez@example.com", null, "Spain", null);
        Guest black = new Guest("Eve", "Black", "black@example.com", null, "USA", null);

        when(reservations.findAllByOrderByCheckInDateDesc()).thenReturn(List.of(
                reservation("RSV-4", black, r303, ReservationStatus.CONFIRMED, date(3, 5), date(3, 8), "300.00"),
                reservation("RSV-3", lopez, r202, ReservationStatus.CHECKED_OUT, date(2, 20), date(2, 25), "500.00"),
                reservation("RSV-2", smith, r202, ReservationStatus.CANCELLED, date(2, 10), date(2, 12), "150.00"),
                reservation("RSV-1", doe, r101, ReservationStatus.CONFIRMED, date(2, 1), date(2, 3), "200.00")));
    }

    // ---- text report ----

    @Test
    void textSummaryCountsReservationsNightsAndRevenue() {
        String report = service.managementReport(new ReportRequest(date(2, 1), date(2, 28), false, false, "TEXT"));

        assertEquals("HOTEL MANAGEMENT REPORT\n" + "Period: 2027-02-01 - 2027-02-28\n" + "Reservations: 2\n"
                + "Room nights: 7\n" + "Revenue: EUR 700.00\n", report);
    }

    @Test
    void textDetailsListEveryReservationNewestFirst() {
        String report = service.managementReport(new ReportRequest(date(2, 1), date(2, 28), false, true, "TEXT"));

        assertEquals("HOTEL MANAGEMENT REPORT\n" + "Period: 2027-02-01 - 2027-02-28\n" + "Reservations: 2\n"
                + "Room nights: 7\n" + "Revenue: EUR 700.00\n"
                + "RSV-3 | Maria Lopez | room 202 | CHECKED_OUT | EUR 500.00\n"
                + "RSV-1 | Maria Doe | room 101 | CONFIRMED | EUR 200.00\n", report);
    }

    @Test
    void includingCancelledAddsThemToCountsAndNightsButNotToRevenue() {
        String report = service.managementReport(new ReportRequest(date(2, 1), date(2, 28), true, false, "TEXT"));

        assertEquals("HOTEL MANAGEMENT REPORT\n" + "Period: 2027-02-01 - 2027-02-28\n" + "Reservations: 3\n"
                + "Room nights: 9\n" + "Revenue: EUR 700.00\n", report);
    }

    @Test
    void anyFormatOtherThanCsvGivesTheTextReport() {
        String asText = service.managementReport(new ReportRequest(date(2, 1), date(2, 28), false, false, "TEXT"));

        assertEquals(asText,
                service.managementReport(new ReportRequest(date(2, 1), date(2, 28), false, false, "PDF")));
        assertEquals(asText,
                service.managementReport(new ReportRequest(date(2, 1), date(2, 28), false, false, null)));
    }

    @Test
    void emptyPeriodReportsZeros() {
        String report = service.managementReport(new ReportRequest(date(2, 2), date(2, 9), false, true, "TEXT"));

        assertEquals("HOTEL MANAGEMENT REPORT\n" + "Period: 2027-02-02 - 2027-02-09\n" + "Reservations: 0\n"
                + "Room nights: 0\n" + "Revenue: EUR 0\n", report);
    }

    // ---- csv report ----

    @Test
    void csvHasHeaderAndOneRowPerReservation() {
        String report = service.managementReport(new ReportRequest(date(2, 1), date(2, 28), false, true, "CSV"));

        assertEquals("code,guest,room,arrival,status,total\n" + "RSV-3,Maria Lopez,202,2027-02-20,CHECKED_OUT,500.00\n"
                + "RSV-1,Maria Doe,101,2027-02-01,CONFIRMED,200.00\n", report);
    }

    @Test
    void csvFormatIsMatchedIgnoringCase() {
        String report = service.managementReport(new ReportRequest(date(2, 1), date(2, 28), false, false, "csv"));

        assertTrue(report.startsWith("code,guest,room,arrival,status,total\n"));
    }

    @Test
    void csvIncludesCancelledRowsOnlyWhenAsked() {
        String report = service.managementReport(new ReportRequest(date(2, 1), date(2, 28), true, false, "CSV"));

        assertEquals("code,guest,room,arrival,status,total\n" + "RSV-3,Maria Lopez,202,2027-02-20,CHECKED_OUT,500.00\n"
                + "RSV-2,John Smith,202,2027-02-10,CANCELLED,150.00\n"
                + "RSV-1,Maria Doe,101,2027-02-01,CONFIRMED,200.00\n", report);
    }

    // ---- period ----

    @Test
    void periodBoundariesAreInclusiveOnArrivalDate() {
        String firstDayOnly = service.managementReport(new ReportRequest(date(2, 1), date(2, 1), false, false, "CSV"));
        String lastDayOnly = service.managementReport(new ReportRequest(date(2, 20), date(2, 20), false, false, "CSV"));

        assertTrue(firstDayOnly.contains("RSV-1") && !firstDayOnly.contains("RSV-3"));
        assertTrue(lastDayOnly.contains("RSV-3") && !lastDayOnly.contains("RSV-1"));
    }

    @Test
    void invalidPeriodsAreRejectedWithoutRecordingAnEvent() {
        for (ReportRequest bad : List.of(new ReportRequest(date(2, 2), date(2, 1), false, true, "TEXT"),
                new ReportRequest(null, date(2, 1), false, true, "TEXT"),
                new ReportRequest(date(2, 1), null, false, true, "TEXT"))) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> service.managementReport(bad));
            assertEquals("Invalid report dates", e.getMessage());
        }
        verify(events, never()).save(any());
    }

    @Test
    void generatingAReportRecordsOneAuditEvent() {
        service.managementReport(new ReportRequest(date(2, 1), date(2, 28), false, false, "TEXT"));

        verify(events).save(any(HotelEvent.class));
    }

    // ---- ReportRequest ----

    @Test
    void requestKnowsWhetherItsPeriodIsValid() {
        assertTrue(new ReportRequest(date(2, 1), date(2, 1), false, false, "TEXT").hasValidPeriod());
        assertTrue(new ReportRequest(date(2, 1), date(2, 2), false, false, "TEXT").hasValidPeriod());
        assertFalse(new ReportRequest(date(2, 2), date(2, 1), false, false, "TEXT").hasValidPeriod());
        assertFalse(new ReportRequest(null, date(2, 1), false, false, "TEXT").hasValidPeriod());
    }

    @Test
    void requestRecognizesCsvIgnoringCase() {
        assertTrue(new ReportRequest(date(2, 1), date(2, 2), false, false, "CSV").isCsv());
        assertTrue(new ReportRequest(date(2, 1), date(2, 2), false, false, "csv").isCsv());
        assertFalse(new ReportRequest(date(2, 1), date(2, 2), false, false, "TEXT").isCsv());
        assertFalse(new ReportRequest(date(2, 1), date(2, 2), false, false, null).isCsv());
    }

    // ---- helpers ----

    private static LocalDate date(int month, int day) {
        return LocalDate.of(2027, month, day);
    }

    private static Reservation reservation(String code, Guest guest, Room room, ReservationStatus status,
                                           LocalDate checkIn, LocalDate checkOut, String total) {
        Reservation r = new Reservation();
        r.setCode(code);
        r.setGuest(guest);
        r.setRoom(room);
        r.setStatus(status);
        r.setCheckInDate(checkIn);
        r.setCheckOutDate(checkOut);
        r.setTotalAmount(new BigDecimal(total));
        return r;
    }

}