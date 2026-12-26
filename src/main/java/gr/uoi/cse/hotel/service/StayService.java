package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.Reservation;
import gr.uoi.cse.hotel.model.ReservationStatus;
import gr.uoi.cse.hotel.repository.ReservationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Service
@Transactional
public class StayService {

    private final ReservationService reservationService;
    private final ReservationRepository reservations;
    private final RoomService roomService;
    private final GuestService guestService;
    private final PaymentService paymentService;
    private final  AuditLog auditLog;

    public StayService(ReservationService reservationService, ReservationRepository reservations,
                       RoomService roomService, GuestService guestService,
                       PaymentService paymentService, AuditLog auditLog){
        this.reservationService =  reservationService;
        this.reservations = reservations;
        this.roomService = roomService;
        this.guestService = guestService;
        this.paymentService = paymentService;
        this.auditLog = auditLog;
    }

    public Reservation checkIn(Long id, CheckInDetails details, String actor, boolean sendWelcome) {

        Reservation r = reservationService.getReservation(id);
        requireCanCheckIn(r, details);

        startStay(r, details);
        reservations.save(r);
        roomService.markRoomDirty(r.getRoom());

        auditLog.record("RESERVATION", id, "CHECKED_IN", actor,
                "guests=" + details.guestCount() + ", notes=" + StringsHelper.clean(details.notes()));
        if (sendWelcome)
            auditLog.queueEmail(r.getGuest().getEmail(), "Welcome",
                    "Welcome to our hotel. Room " + r.getRoom().getNumber());
        return r;

    }

    private void requireCanCheckIn(Reservation r, CheckInDetails details) {
        if (r.getStatus() != ReservationStatus.CONFIRMED)
            throw new IllegalStateException("Only confirmed reservations can check in");
        if (!LocalDate.now().equals(r.getCheckInDate()))
            throw new IllegalStateException("Check-in is allowed only on arrival date");
        if (details.adults() < 1 || details.guestCount() > r.getRoom().getCapacity())
            throw new IllegalArgumentException("Invalid guest count");
        if (details.documentNumber() == null || details.documentNumber().trim().length() < 5)
            throw new IllegalArgumentException("Identity document is required");
        if (!details.roomInspected() || !r.getRoom().isClean())
            throw new IllegalStateException("Room must be inspected and clean");
    }

    private void startStay(Reservation r, CheckInDetails details) {
        LocalDateTime now = LocalDateTime.now();
        r.setAdults(details.adults());
        r.setChildren(details.children());
        r.getGuest().setDocumentNumber(details.documentNumber().trim());
        r.setStatus(ReservationStatus.CHECKED_IN);
        r.setActualCheckIn(now);
        r.setUpdatedAt(now);
    }

    public Reservation checkOut(Long id, ExtraCharges charges, String paymentMethod, String paymentReference,
                                String actor, boolean emailInvoice) {

        Reservation r = reservationService.getReservation(id);
        requireCanCheckOut(r, charges);

        BigDecimal extra = charges.total();
        r.setTotalAmount(r.getTotalAmount().add(extra));
        settleBalance(r, paymentMethod, paymentReference, actor);

        completeStay(r);
        reservations.save(r);
        roomService.markRoomDirty(r.getRoom());

        auditLog.record("RESERVATION", id, "CHECKED_OUT", actor,
                "extra charges=" + extra + ", total=" + r.getTotalAmount());
        if (emailInvoice)
            auditLog.queueEmail(r.getGuest().getEmail(), "Invoice " + r.getCode(),
                    "Total EUR " + r.getTotalAmount() + ", paid EUR " + r.getPaidAmount());
        return r;

    }

    private void requireCanCheckOut(Reservation r, ExtraCharges charges) {
        if (r.getStatus() != ReservationStatus.CHECKED_IN)
            throw new IllegalStateException("Only checked-in reservations can check out");
        if (charges == null || !charges.areValid())
            throw new IllegalArgumentException("Charges cannot be negative");
    }

    private void settleBalance(Reservation r, String paymentMethod, String paymentReference, String actor) {
        BigDecimal balance = r.getTotalAmount().subtract(r.getPaidAmount());
        if (balance.signum() > 0)
            paymentService.receivePayment(r, balance, paymentMethod, paymentReference, actor);
    }

    private void completeStay(Reservation r) {
        LocalDateTime now = LocalDateTime.now();
        r.setStatus(ReservationStatus.CHECKED_OUT);
        r.setActualCheckOut(now);
        r.setUpdatedAt(now);
        guestService.recordCompletedStay(r.getGuest(), r.getTotalAmount());
    }
}
