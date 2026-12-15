package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.Reservation;
import gr.uoi.cse.hotel.model.ReservationStatus;
import gr.uoi.cse.hotel.repository.ReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

@Service
@Transactional
public class ReportService {

    private final ReservationRepository reservations;
    private final AuditLog audit;

    public ReportService(ReservationRepository reservations, AuditLog audit){
        this.reservations = reservations;
        this.audit= audit;
    }

    public String managementReport(LocalDate from, LocalDate to, boolean includeCancelled, boolean details,
                                   String format) {
        if (from == null || to == null || to.isBefore(from))
            throw new IllegalArgumentException("Invalid report dates");
        List<Reservation> list = reservations.findAllByOrderByCheckInDateDesc().stream()
                .filter(r -> !r.getCheckInDate().isBefore(from) && !r.getCheckInDate().isAfter(to))
                .filter(r -> includeCancelled || r.getStatus() != ReservationStatus.CANCELLED).toList();
        BigDecimal revenue = list.stream().filter(r -> r.getStatus() != ReservationStatus.CANCELLED)
                .map(Reservation::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        long nights = list.stream().mapToLong(
                        r -> Duration.between(r.getCheckInDate().atStartOfDay(), r.getCheckOutDate().atStartOfDay()).toDays())
                .sum();
        StringBuilder b = new StringBuilder();
        if ("CSV".equalsIgnoreCase(format)) {
            b.append("code,guest,room,arrival,status,total\n");
            for (Reservation r : list)
                b.append(r.getCode()).append(',').append(r.getGuest().getFullName()).append(',')
                        .append(r.getRoom().getNumber()).append(',').append(r.getCheckInDate()).append(',')
                        .append(r.getStatus()).append(',').append(r.getTotalAmount()).append('\n');

        } else {
            b.append("HOTEL MANAGEMENT REPORT\nPeriod: ").append(from).append(" - ").append(to)
                    .append("\nReservations: ").append(list.size()).append("\nRoom nights: ").append(nights)
                    .append("\nRevenue: EUR ").append(revenue).append('\n');
            if (details)
                for (Reservation r : list)
                    b.append(r.getCode()).append(" | ").append(r.getGuest().getFullName()).append(" | room ")
                            .append(r.getRoom().getNumber()).append(" | ").append(r.getStatus()).append(" | EUR ")
                            .append(r.getTotalAmount()).append('\n');

        }
        audit.record("REPORT", null, "GENERATED", "manager",
                "period=" + from + "/" + to + ", rows=" + list.size());
        return b.toString();

    }
}
