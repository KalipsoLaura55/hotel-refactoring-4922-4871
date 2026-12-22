package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.Reservation;
import gr.uoi.cse.hotel.model.ReservationStatus;
import gr.uoi.cse.hotel.repository.ReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

@Service
@Transactional
public class ReportService {

    private final ReservationRepository reservations;
    private final AuditLog audit;

    public ReportService(ReservationRepository reservations, AuditLog audit) {
        this.reservations = reservations;
        this.audit = audit;
    }

    public String managementReport(ReportRequest request) {
        requireValidPeriod(request);
        List<Reservation> list = reservationsFor(request);

        String report = request.isCsv() ? csvReport(list) : textReport(request, list);

        audit.record("REPORT", null, "GENERATED", "manager",
                "period=" + request.from() + "/" + request.to() + ", rows=" + list.size());
        return report;

    }

    private void requireValidPeriod(ReportRequest request) {
        if (!request.hasValidPeriod())
            throw new IllegalArgumentException("Invalid report dates");
    }

    private List<Reservation> reservationsFor(ReportRequest request) {
        return reservations.findAllByOrderByCheckInDateDesc().stream()
                .filter(r -> !r.getCheckInDate().isBefore(request.from())
                        && !r.getCheckInDate().isAfter(request.to()))
                .filter(r -> request.includeCancelled() || r.getStatus() != ReservationStatus.CANCELLED).toList();
    }

    private String csvReport(List<Reservation> list) {
        StringBuilder builder = new StringBuilder("code,guest,room,arrival,status,total\n");
        for (Reservation r : list)
            builder.append(csvRow(r));
        return builder.toString();
    }

    private String csvRow(Reservation res) {
        return res.getCode() + ',' + res.getGuest().getFullName() + ',' + res.getRoom().getNumber() + ','
                + res.getCheckInDate() + ',' + res.getStatus() + ',' + res.getTotalAmount() + '\n';
    }

    private String textReport(ReportRequest request, List<Reservation> list) {
        StringBuilder builder = new StringBuilder();
        builder.append("HOTEL MANAGEMENT REPORT\nPeriod: ").append(request.from()).append(" - ").append(request.to())
                .append("\nReservations: ").append(list.size()).append("\nRoom nights: ").append(roomNights(list))
                .append("\nRevenue: EUR ").append(revenue(list)).append('\n');
        if (request.details())
            for (Reservation res : list)
                builder.append(textRow(res));
        return builder.toString();
    }

    private String textRow(Reservation res) {
        return res.getCode() + " | " + res.getGuest().getFullName() + " | room " + res.getRoom().getNumber() + " | "
                + res.getStatus() + " | EUR " + res.getTotalAmount() + '\n';
    }

    //counts every reservation that was not cancelled
    private BigDecimal revenue(List<Reservation> list) {
        return list.stream().filter(res -> res.getStatus() != ReservationStatus.CANCELLED)
                .map(Reservation::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private long roomNights(List<Reservation> list) {
        return list.stream().mapToLong(this::nightsOf).sum();
    }

    private long nightsOf(Reservation res) {
        return Duration.between(res.getCheckInDate().atStartOfDay(), res.getCheckOutDate().atStartOfDay()).toDays();
    }

}