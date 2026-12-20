package gr.uoi.cse.hotel.service;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class StayDetailsTest {

    LocalDate today = LocalDate.now();

    @Test
    void validDetailsHaveNoErrors() {
        assertTrue(stay(1L, today.plusDays(1), today.plusDays(3), 2, 1, "quiet room", "DIRECT").validate().isEmpty());
    }

    @Test
    void everyMissingFieldIsReportedInOrder() {
        StayDetails stay = new StayDetails(null, null, null, 0, -1, false, false, false, null, null, null);

        assertEquals(List.of("Room is required", "Check-in date is required", "Check-out date is required",
                        "At least one adult is required", "Children cannot be negative", "A valid source is required"),
                stay.validate());
    }

    @Test
    void checkOutMustBeAfterCheckIn() {
        assertEquals(List.of("Check-out must be after check-in"),
                stay(1L, today.plusDays(2), today.plusDays(2), 1, 0, null, "DIRECT").validate());
        assertEquals(List.of("Check-out must be after check-in"),
                stay(1L, today.plusDays(3), today.plusDays(2), 1, 0, null, "DIRECT").validate());
    }

    @Test
    void checkInTodayIsAllowedButYesterdayIsNot() {
        assertTrue(stay(1L, today, today.plusDays(1), 1, 0, null, "DIRECT").validate().isEmpty());
        assertEquals(List.of("Check-in cannot be in the past"),
                stay(1L, today.minusDays(1), today.plusDays(1), 1, 0, null, "DIRECT").validate());
    }

    @Test
    void specialRequestsAreLimitedTo1000Characters() {
        assertTrue(stay(1L, today, today.plusDays(1), 1, 0, "x".repeat(1000), "DIRECT").validate().isEmpty());
        assertEquals(List.of("Special requests must not exceed 1000 characters"),
                stay(1L, today, today.plusDays(1), 1, 0, "x".repeat(1001), "DIRECT").validate());
    }

    @Test
    void onlyKnownSourcesAreAccepted() {
        for (String source : List.of("DIRECT", "PHONE", "BOOKING_SITE", "AGENCY"))
            assertTrue(stay(1L, today, today.plusDays(1), 1, 0, null, source).validate().isEmpty(), source);

        assertEquals(List.of("A valid source is required"),
                stay(1L, today, today.plusDays(1), 1, 0, null, "WALK_IN").validate());
        // matching is case-sensitive
        assertEquals(List.of("A valid source is required"),
                stay(1L, today, today.plusDays(1), 1, 0, null, "direct").validate());
    }

    @Test
    void guestCountIsAdultsPlusChildren() {
        assertEquals(3, stay(1L, today, today.plusDays(1), 2, 1, null, "DIRECT").guestCount());
    }

    @Test
    void quoteDetailsLeaveRequestsAndSourceEmpty() {
        StayDetails quote = StayDetails.forQuote(1L, today, today.plusDays(2), 2, 1, true, false, true, "SUMMER10");

        assertEquals(1L, quote.roomId());
        assertEquals(3, quote.guestCount());
        assertTrue(quote.breakfast());
        assertFalse(quote.parking());
        assertTrue(quote.airportTransfer());
        assertEquals("SUMMER10", quote.promoCode());
        assertNull(quote.specialRequests());
        assertNull(quote.source());
    }

    private StayDetails stay(Long roomId, LocalDate checkIn, LocalDate checkOut, int adults, int children,
                             String specialRequests, String source) {
        return new StayDetails(roomId, checkIn, checkOut, adults, children, false, false, false, specialRequests,
                source, null);
    }

}