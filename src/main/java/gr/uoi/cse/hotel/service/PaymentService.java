package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.Payment;
import gr.uoi.cse.hotel.model.PaymentStatus;
import gr.uoi.cse.hotel.model.Reservation;
import gr.uoi.cse.hotel.model.ReservationStatus;
import gr.uoi.cse.hotel.repository.PaymentRepository;
import gr.uoi.cse.hotel.repository.ReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import  java.util.List;


@Service
@Transactional
public class PaymentService {

    private static final List<String> PAYMENT_METHODS = List.of("CASH", "CARD", "BANK_TRANSFER");

    private final PaymentRepository payments;
    private final ReservationRepository reservations;
    private final AuditLog audit;

    public PaymentService(PaymentRepository payments, ReservationRepository reservations,
                          AuditLog audit) {
        this.payments = payments;
        this.reservations = reservations;
        this.audit = audit;
    }

    public Payment recordPayment(Long id, BigDecimal amount, String method, String reference, String actor,
                                 boolean sendReceipt) {
        Reservation r = reservations.findById(id).orElseThrow(() -> new
                IllegalArgumentException("Reservation not found"));
        Payment p = receivePayment(r, amount, method, reference, actor);
        if (sendReceipt)
            audit.queueEmail(r.getGuest().getEmail(), "Payment receipt", "Received EUR " + amount
                    + " for " + r.getCode());
        return p;

    }

    // changed name to avoid confusion
    public Payment receivePayment(Reservation r, BigDecimal amount, String method, String reference,
                                  String actor) {
        if (amount == null || amount.signum() <= 0)
            throw new IllegalArgumentException("Payment amount must be positive");
        if (method == null || !PAYMENT_METHODS.contains(method))
            throw new IllegalArgumentException("Invalid payment method");
        if (reference == null || reference.isBlank())
            throw new IllegalArgumentException("Payment reference is required");
        Payment p = payments.save(new Payment(r, amount, method, reference.trim(), LocalDateTime.now(), false));
        r.setPaidAmount(r.getPaidAmount().add(amount));
        r.setPaymentStatus(r.getPaidAmount().compareTo(r.getTotalAmount()) >= 0 ? PaymentStatus.PAID
                : PaymentStatus.PARTIALLY_PAID);
        if (r.getStatus() == ReservationStatus.PENDING)
            r.setStatus(ReservationStatus.CONFIRMED);
        reservations.save(r);
        audit.record("PAYMENT", p.getId(), "RECEIVED", actor,
                "reservation=" + r.getCode() + ", amount=" + amount);
        return p;
    }

    //todo may change when we extract reservation service but i thought it fit better here
    public void refundOnCancellation(Reservation r, BigDecimal amount){
        payments.save(new Payment(r, amount.negate(), "REFUND", "CANCEL-" + r.getCode(),
                LocalDateTime.now(), true));
        r.setPaidAmount(r.getPaidAmount().subtract(amount));
        r.setPaymentStatus(PaymentStatus.REFUNDED);
    }

    public List<Payment> findByReservation(Long reservationId){
        return payments.findByReservationIdOrderByPaidAt(reservationId);
    }
}
