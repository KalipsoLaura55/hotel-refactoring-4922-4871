package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.PaymentStatus;
import gr.uoi.cse.hotel.model.Reservation;
import gr.uoi.cse.hotel.model.ReservationStatus;

import java.time.LocalDate;
import java.util.function.Predicate;

public record ReservationFilter(String query, String status, LocalDate from, LocalDate to, String source,
                                boolean unpaidOnly) {

    private static final String ALL = "ALL";
    private static final Predicate<Reservation> ANY = x -> true;

    public Predicate<Reservation> toPredicate() {
        Predicate<Reservation> filter = matchesQuery().and(hasStatus()).and(endsOnOrAfter()).and(startsOnOrBefore())
                .and(hasSource());
        return unpaidOnly ? filter.and(isUnpaidAndActive()) : filter;
    }

    private Predicate<Reservation> matchesQuery() {
        if (query == null || query.isBlank())
            return ANY;
        String q = query.trim().toLowerCase();
        return x -> x.getCode().toLowerCase().contains(q) || x.getGuest().getFullName().toLowerCase().contains(q)
                || x.getGuest().getEmail().toLowerCase().contains(q)
                || x.getRoom().getNumber().toLowerCase().contains(q);
    }

    private Predicate<Reservation> hasStatus() {
        if (isUnset(status))
            return ANY;
        ReservationStatus wanted = ReservationStatus.valueOf(status);
        return x -> x.getStatus() == wanted;
    }

    private Predicate<Reservation> endsOnOrAfter() {
        if (from == null)
            return ANY;
        return x -> !x.getCheckOutDate().isBefore(from);
    }

    private Predicate<Reservation> startsOnOrBefore() {
        if (to == null)
            return ANY;
        return x -> !x.getCheckInDate().isAfter(to);
    }

    private Predicate<Reservation> hasSource() {
        if (isUnset(source))
            return ANY;
        return x -> source.equalsIgnoreCase(x.getSource());
    }

    private Predicate<Reservation> isUnpaidAndActive() {
        return x -> x.getPaymentStatus() != PaymentStatus.PAID && x.getStatus() != ReservationStatus.CANCELLED;
    }

    private static boolean isUnset(String criterion) {
        return criterion == null || criterion.isBlank() || criterion.equals(ALL);
    }

}