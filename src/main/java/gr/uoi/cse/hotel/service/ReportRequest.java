package gr.uoi.cse.hotel.service;

import java.time.LocalDate;

public record ReportRequest(LocalDate from, LocalDate to, boolean includeCancelled, boolean details,
                            String format) {

    public boolean hasValidPeriod() {
        return from != null && to != null && !to.isBefore(from);
    }

    public boolean isCsv() {
        return "CSV".equalsIgnoreCase(format);
    }
}