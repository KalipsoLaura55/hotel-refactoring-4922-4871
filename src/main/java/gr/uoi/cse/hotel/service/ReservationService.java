package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;
import gr.uoi.cse.hotel.service.PricingCalculator.PriceBreakdown;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Predicate;

@Service
@Transactional
public class ReservationService {

	private static final DateTimeFormatter CODE_TIME = DateTimeFormatter.ofPattern("yyMMddHHmmss");
	private static final String ALL = "ALL";
	private static final Predicate<Reservation> ANY = x -> true;

	private final RoomService roomService;
	private final GuestService guestService;
	private final ReservationRepository reservations;

	private final PaymentService paymentService;
	private final AuditLog audit;
	private final PricingCalculator pricing;

	public ReservationService(RoomService roomService, GuestService guestService, ReservationRepository reservations, PaymentService paymentService,
							  AuditLog audit, PricingCalculator pricing) {
		this.roomService = roomService;
		this.guestService = guestService;
		this.reservations = reservations;
		this.paymentService = paymentService;
		this.audit = audit;
		this.pricing = pricing;

	}

	public List<Reservation> searchReservations(String query, String status, LocalDate from, LocalDate to,
												String source, boolean unpaidOnly) {

		Predicate<Reservation> filter = matchesQuery(query).and(hasStatus(status)).and(endsOnOrAfter(from))
				.and(startsOnOrBefore(to)).and(hasSource(source));
		if (unpaidOnly)
			filter = filter.and(isUnpaidAndActive());

		return reservations.findAllByOrderByCheckInDateDesc().stream().filter(filter).toList();

	}

	private Predicate<Reservation> matchesQuery(String query) {
		if (query == null || query.isBlank())
			return ANY;
		String q = query.trim().toLowerCase();
		return x -> x.getCode().toLowerCase().contains(q) || x.getGuest().getFullName().toLowerCase().contains(q)
				|| x.getGuest().getEmail().toLowerCase().contains(q)
				|| x.getRoom().getNumber().toLowerCase().contains(q);
	}

	private Predicate<Reservation> hasStatus(String status) {
		if (isUnset(status))
			return ANY;
		ReservationStatus wanted = ReservationStatus.valueOf(status);
		return x -> x.getStatus() == wanted;
	}

	private Predicate<Reservation> endsOnOrAfter(LocalDate from) {
		if (from == null)
			return ANY;
		return x -> !x.getCheckOutDate().isBefore(from);
	}

	private Predicate<Reservation> startsOnOrBefore(LocalDate to) {
		if (to == null)
			return ANY;
		return x -> !x.getCheckInDate().isAfter(to);
	}

	private Predicate<Reservation> hasSource(String source) {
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

	public BigDecimal quoteReservation(StayDetails stay, boolean vip) {

		if (stay.roomId() == null)
			throw new IllegalArgumentException("Room is required");

		if (stay.checkIn() == null || stay.checkOut() == null || !stay.checkOut().isAfter(stay.checkIn()))
			throw new IllegalArgumentException("Check-out must be after check-in");

		Room room = roomService.getRoom(stay.roomId());

		if (stay.adults() < 1 || stay.guestCount() > room.getCapacity())
			throw new IllegalArgumentException("Guest count exceeds room capacity");

		return pricing.calculatePrice(room, stay, vip).total();

	}

	public Reservation createReservation(Long guestId, StayDetails stay, BigDecimal deposit, String paymentMethod,
										 String actor, boolean sendConfirmation) {

		List<String> errors = new ArrayList<>();
		if (guestId == null)
			errors.add("Guest is required");
		errors.addAll(stay.validate());
		Validation.failIfAny(errors);

		Guest guest = guestService.getGuest(guestId);
		Room room = roomService.getRoom(stay.roomId());
		requireBookable(room, stay.guestCount());
		requireNoOverlap(stay, null);

		PriceBreakdown price = pricing.calculatePrice(room, stay, guest.isVip());
		boolean hasDeposit = deposit != null && deposit.compareTo(BigDecimal.ZERO) > 0;

		LocalDateTime now = LocalDateTime.now();
		Reservation r = reservations.save(newReservation(guest, room, stay, price, hasDeposit, now));

		if (hasDeposit)
			paymentService.receivePayment(r, deposit, paymentMethod, "DEPOSIT-" + r.getCode(), actor);

		audit.record("RESERVATION", r.getId(), "CREATED", actor,
				"room=" + room.getNumber() + ", total=" + price.total(), now);

		if (sendConfirmation)
			audit.queueEmail(guest.getEmail(), "Reservation " + r.getCode(),
					"Stay " + stay.checkIn() + " to " + stay.checkOut() + ", total EUR " + price.total());

		return r;

	}

	public Reservation updateReservation(Long id, StayDetails stay, String actor, boolean notifyGuest) {

		Reservation r = getReservation(id);

		Validation.failIfAny(stay.validate());
		if (r.getStatus() == ReservationStatus.CHECKED_OUT || r.getStatus() == ReservationStatus.CANCELLED)
			throw new IllegalStateException("Completed or cancelled reservation cannot be edited");

		Room room = roomService.getRoom(stay.roomId());
		requireBookable(room, stay.guestCount());
		requireNoOverlap(stay, id);

		PriceBreakdown price = pricing.calculatePrice(room, stay, r.getGuest().isVip());
		String changes = describeChanges(r, room, stay, price);

		applyStay(r, room, stay, price);
		r.setUpdatedAt(LocalDateTime.now());
		reservations.save(r);

		audit.record("RESERVATION", id, "UPDATED", actor, changes);
		if (notifyGuest)
			audit.queueEmail(r.getGuest().getEmail(), "Reservation updated", changes);
		return r;

	}

	private void requireBookable(Room room, int guestCount) {
		if (!room.isActive())
			throw new IllegalStateException("Inactive room cannot be reserved");
		if (guestCount > room.getCapacity())
			throw new IllegalArgumentException("Guest count exceeds room capacity");
	}

	// ignoredReservationId is the reservation being edited, null if new
	private void requireNoOverlap(StayDetails stay, Long ignoredReservationId) {
		boolean taken = reservations.overlapping(stay.roomId(), stay.checkIn(), stay.checkOut()).stream()
				.anyMatch(x -> ignoredReservationId == null || !x.getId().equals(ignoredReservationId));
		if (taken)
			throw new IllegalStateException("Room is not available for these dates");
	}

	private Reservation newReservation(Guest guest, Room room, StayDetails stay, PriceBreakdown price,
									   boolean hasDeposit, LocalDateTime now) {
		Reservation res = new Reservation();
		res.setCode("RSV-" + now.format(CODE_TIME) + "-" + (reservations.count() + 1));
		res.setGuest(guest);
		applyStay(res, room, stay, price);
		res.setPaidAmount(BigDecimal.ZERO);
		res.setPaymentStatus(PaymentStatus.UNPAID);
		res.setStatus(hasDeposit ? ReservationStatus.CONFIRMED : ReservationStatus.PENDING);
		res.setCreatedAt(now);
		res.setUpdatedAt(now);
		return res;
	}

	private void applyStay(Reservation res, Room room, StayDetails stay, PriceBreakdown price) {
		res.setRoom(room);
		res.setCheckInDate(stay.checkIn());
		res.setCheckOutDate(stay.checkOut());
		res.setAdults(stay.adults());
		res.setChildren(stay.children());
		res.setBreakfast(stay.breakfast());
		res.setParking(stay.parking());
		res.setAirportTransfer(stay.airportTransfer());
		res.setSpecialRequests(StringsHelper.clean(stay.specialRequests()));
		res.setSource(stay.source());
		res.setRoomAmount(price.roomAmount());
		res.setExtrasAmount(price.extras());
		res.setDiscountAmount(price.discount());
		res.setTotalAmount(price.total());
	}

	private String describeChanges(Reservation res, Room newRoom, StayDetails stay, PriceBreakdown price) {
		return "room=" + res.getRoom().getNumber() + "->" + newRoom.getNumber() + ", dates=" + res.getCheckInDate() + "/"
				+ res.getCheckOutDate() + "->" + stay.checkIn() + "/" + stay.checkOut() + ", total="
				+ res.getTotalAmount() + "->" + price.total();
	}

	public Reservation cancelReservation(Long id, String reason, boolean waiveFee, boolean refund, String actor,
										 boolean notifyGuest) {

		Reservation res = getReservation(id);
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

	public Reservation checkIn(Long id, CheckInDetails details, String actor, boolean sendWelcome) {

		Reservation r = getReservation(id);
		requireCanCheckIn(r, details);

		startStay(r, details);
		reservations.save(r);
		roomService.markRoomDirty(r.getRoom());

		audit.record("RESERVATION", id, "CHECKED_IN", actor,
				"guests=" + details.guestCount() + ", notes=" + StringsHelper.clean(details.notes()));
		if (sendWelcome)
			audit.queueEmail(r.getGuest().getEmail(), "Welcome",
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

		Reservation r = getReservation(id);
		requireCanCheckOut(r, charges);

		BigDecimal extra = charges.total();
		r.setTotalAmount(r.getTotalAmount().add(extra));
		settleBalance(r, paymentMethod, paymentReference, actor);

		completeStay(r);
		reservations.save(r);
		roomService.markRoomDirty(r.getRoom());

		audit.record("RESERVATION", id, "CHECKED_OUT", actor,
				"extra charges=" + extra + ", total=" + r.getTotalAmount());
		if (emailInvoice)
			audit.queueEmail(r.getGuest().getEmail(), "Invoice " + r.getCode(),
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
		recordCompletedStay(r.getGuest(), r.getTotalAmount());
	}

	private void recordCompletedStay(Guest guest, BigDecimal totalPaid) {
		guest.setStays(guest.getStays() + 1);
		guest.setLoyaltyPoints(guest.getLoyaltyPoints() + loyaltyPointsFor(totalPaid));
	}

	private int loyaltyPointsFor(BigDecimal total) {
		return total.intValue() / 10;
	}

	public Reservation getReservation(Long id) {
		return reservations.findById(id).orElseThrow(() -> new IllegalArgumentException("Reservation not found"));
	}

	public List<Reservation> allReservations() {
		return reservations.findAllByOrderByCheckInDateDesc();
	}

}