package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.Reservation;
import gr.uoi.cse.hotel.model.ReservationStatus;
import gr.uoi.cse.hotel.repository.ReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Service
@Transactional
public class CancellationService {

    private final ReservationService reservationService;
    private final ReservationRepository reservations;
    private final PaymentService paymentService;
    private final AuditLog audit;

    public CancellationService(ReservationService reservationService, ReservationRepository reservations,
                               PaymentService paymentService, AuditLog audit){
        this.reservationService = reservationService;
        this.reservations = reservations;
        this.paymentService = paymentService;
        this.audit = audit;
    }

    public Reservation cancelReservation(Long id, String reason, boolean waiveFee, boolean refund, String actor,
                                         boolean notifyGuest) {

        Reservation res = reservationService.getReservation(id);
        requireCancellable(res, reason);

        BigDecimal fee = waiveFee ? BigDecimal.ZERO : cancellationFee(res);
        BigDecimal refundAmount = refundDue(res, fee);
        if (refund && refundAmount.compareTo(BigDecimal.ZERO) > 0)
            paymentService.refundOnCancellation(res, refundAmount);

        res.setStatus(ReservationStatus.CANCELLED);
        res.setUpdatedAt(LocalDateTime.now());
        reservations.save(res);

        audit.record("RESERVATION", id, "CANCELLED", actor,
                "reason=" + reason.trim() + ", fee=" + fee + ", refund=" + refundAmount);
        if (notifyGuest)
            audit.queueEmail(res.getGuest().getEmail(), "Reservation cancelled",
                    "Cancellation fee EUR " + fee + ", refund EUR " + refundAmount);
        return res;

    }

    private void requireCancellable(Reservation r, String reason) {
        if (r.getStatus() == ReservationStatus.CHECKED_IN || r.getStatus() == ReservationStatus.CHECKED_OUT)
            throw new IllegalStateException("Checked-in or completed stay cannot be cancelled");
        if (r.getStatus() == ReservationStatus.CANCELLED)
            throw new IllegalStateException("Reservation is already cancelled");
        if (reason == null || reason.trim().length() < 5)
            throw new IllegalArgumentException("Cancellation reason must have at least 5 characters");
    }

    private BigDecimal cancellationFee(Reservation r) {
        long daysUntilArrival = Duration
                .between(LocalDate.now().atStartOfDay(), r.getCheckInDate().atStartOfDay()).toDays();

        if (daysUntilArrival < 1)
            return r.getTotalAmount();
        if (daysUntilArrival < 3)
            return r.getTotalAmount().multiply(new BigDecimal("0.50"));
        if (daysUntilArrival < 7)
            return averageNightlyRate(r);
        return BigDecimal.ZERO;
    }

    private BigDecimal averageNightlyRate(Reservation r) {
        long nights = Math.max(1,
                Duration.between(r.getCheckInDate().atStartOfDay(), r.getCheckOutDate().atStartOfDay()).toDays());
        return r.getRoomAmount().divide(new BigDecimal(nights), 2, RoundingMode.HALF_UP);
    }

    private BigDecimal refundDue(Reservation r, BigDecimal fee) {
        return r.getPaidAmount().subtract(fee).max(BigDecimal.ZERO);
    }
}
