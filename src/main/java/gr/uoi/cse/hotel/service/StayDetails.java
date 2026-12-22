package gr.uoi.cse.hotel.service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public record StayDetails(Long roomId, LocalDate checkIn, LocalDate checkOut, int adults, int children,
                          boolean breakfast, boolean parking, boolean airportTransfer, String specialRequests, String source,
                          String promoCode) {

    private static final List<String> SOURCES = List.of("DIRECT", "PHONE", "BOOKING_SITE", "AGENCY");
    private static final int MAX_SPECIAL_REQUESTS_LENGTH = 1000;

   // no requests and source for quote only - will not pass validation!!
    public static StayDetails forQuote(Long roomId, LocalDate checkIn, LocalDate checkOut, int adults, int children,
                                       boolean breakfast, boolean parking, boolean airportTransfer, String promoCode) {
        return new StayDetails(roomId, checkIn, checkOut, adults, children, breakfast, parking, airportTransfer, null,
                null, promoCode);
    }

    public int guestCount() {
        return adults + children;
    }

    public long nights() {
        return Duration.between(checkIn.atStartOfDay(), checkOut.atStartOfDay()).toDays();
    }

    public List<String> validate() {
        List<String> errors = new ArrayList<>();

        if (roomId == null)
            errors.add("Room is required");
        if (checkIn == null)
            errors.add("Check-in date is required");
        if (checkOut == null)
            errors.add("Check-out date is required");
        if (checkIn != null && checkOut != null && !checkOut.isAfter(checkIn))
            errors.add("Check-out must be after check-in");
        if (checkIn != null && checkIn.isBefore(LocalDate.now()))
            errors.add("Check-in cannot be in the past");
        if (adults < 1)
            errors.add("At least one adult is required");
        if (children < 0)
            errors.add("Children cannot be negative");
        if (specialRequests != null && specialRequests.length() > MAX_SPECIAL_REQUESTS_LENGTH)
            errors.add("Special requests must not exceed " + MAX_SPECIAL_REQUESTS_LENGTH + " characters");
        if (source == null || !SOURCES.contains(source))
            errors.add("A valid source is required");

        return errors;
    }

}