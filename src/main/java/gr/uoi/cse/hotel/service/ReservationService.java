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

@Service
@Transactional
public class ReservationService {

	private static final DateTimeFormatter CODE_TIME = DateTimeFormatter.ofPattern("yyMMddHHmmss");

	private final RoomService roomService;
	private final GuestService guestService;
	private final ReservationRepository reservations;

	private final PaymentService paymentService;
	private final AuditLog audit;
	private final PricingCalculator pricing;

	public ReservationService(RoomService r, GuestService g, ReservationRepository b, PaymentService p,
							  AuditLog audit, PricingCalculator pricing) {
		roomService = r;
		guestService = g;
		reservations = b;
		paymentService = p;
		this.audit = audit;
		this.pricing = pricing;

	}

	public List<Reservation> searchReservations(String query, String status, LocalDate from, LocalDate to,
												String source, boolean unpaidOnly) {

		List<Reservation> result = new ArrayList<>(reservations.findAllByOrderByCheckInDateDesc());

		if (query != null && !query.isBlank()) {
			String q = query.trim().toLowerCase();
			result = result.stream()
					.filter(x -> x.getCode().toLowerCase().contains(q)
							|| x.getGuest().getFullName().toLowerCase().contains(q)
							|| x.getGuest().getEmail().toLowerCase().contains(q)
							|| x.getRoom().getNumber().toLowerCase().contains(q))
					.toList();

		}

		if (status != null && !status.isBlank() && !status.equals("ALL")) {
			ReservationStatus s = ReservationStatus.valueOf(status);
			result = result.stream().filter(x -> x.getStatus() == s).toList();

		}

		if (from != null)
			result = result.stream().filter(x -> !x.getCheckOutDate().isBefore(from)).toList();

		if (to != null)
			result = result.stream().filter(x -> !x.getCheckInDate().isAfter(to)).toList();

		if (source != null && !source.isBlank() && !source.equals("ALL"))
			result = result.stream().filter(x -> source.equalsIgnoreCase(x.getSource())).toList();

		if (unpaidOnly)
			result = result.stream().filter(
							x -> x.getPaymentStatus() != PaymentStatus.PAID && x.getStatus() != ReservationStatus.CANCELLED)
					.toList();

		return result;

	}

	public BigDecimal quoteReservation(Long roomId, LocalDate checkIn, LocalDate checkOut, int adults, int children,
									   boolean breakfast, boolean parking, boolean transfer, String promoCode, boolean vip) {

		if (roomId == null)
			throw new IllegalArgumentException("Room is required");

		if (checkIn == null || checkOut == null || !checkOut.isAfter(checkIn))
			throw new IllegalArgumentException("Check-out must be after check-in");

		Room room = roomService.getRoom(roomId);

		if (adults < 1 || adults + children > room.getCapacity())
			throw new IllegalArgumentException("Guest count exceeds room capacity");

		return pricing.calculatePrice(room, checkIn, checkOut, adults + children, breakfast, parking, transfer, promoCode,
				vip).total();

	}

	public Reservation createReservation(Long guestId, Long roomId, LocalDate checkIn, LocalDate checkOut, int adults,
										 int children, boolean breakfast, boolean parking, boolean airportTransfer, String specialRequests,
										 String source, String promoCode, BigDecimal deposit, String paymentMethod, String actor,
										 boolean sendConfirmation) {

		StayDetails stay = new StayDetails(roomId, checkIn, checkOut, adults, children, breakfast, parking,
				airportTransfer, specialRequests, source, promoCode);

		List<String> errors = new ArrayList<>();
		if (guestId == null)
			errors.add("Guest is required");
		errors.addAll(stay.validate());
		Validation.failIfAny(errors);

		Guest guest = guestService.getGuest(guestId);
		Room room = roomService.getRoom(roomId);
		requireBookable(room, stay.guestCount());
		requireNoOverlap(stay, null);

		PriceBreakdown price = priceFor(room, stay, guest.isVip());
		boolean hasDeposit = deposit != null && deposit.compareTo(BigDecimal.ZERO) > 0;

		LocalDateTime now = LocalDateTime.now();
		Reservation r = reservations.save(newReservation(guest, room, stay, price, hasDeposit, now));

		if (hasDeposit)
			paymentService.receivePayment(r, deposit, paymentMethod, "DEPOSIT-" + r.getCode(), actor);

		audit.record("RESERVATION", r.getId(), "CREATED", actor,
				"room=" + room.getNumber() + ", total=" + price.total(), now);

		if (sendConfirmation)
			audit.queueEmail(guest.getEmail(), "Reservation " + r.getCode(),
					"Stay " + checkIn + " to " + checkOut + ", total EUR " + price.total());

		return r;

	}

	public Reservation updateReservation(Long id, Long roomId, LocalDate checkIn, LocalDate checkOut, int adults,
										 int children, boolean breakfast, boolean parking, boolean airportTransfer, String specialRequests,
										 String source, String promoCode, String actor, boolean notifyGuest) {

		Reservation r = getReservation(id);
		StayDetails stay = new StayDetails(roomId, checkIn, checkOut, adults, children, breakfast, parking,
				airportTransfer, specialRequests, source, promoCode);

		Validation.failIfAny(stay.validate());
		if (r.getStatus() == ReservationStatus.CHECKED_OUT || r.getStatus() == ReservationStatus.CANCELLED)
			throw new IllegalStateException("Completed or cancelled reservation cannot be edited");

		Room room = roomService.getRoom(roomId);
		requireBookable(room, stay.guestCount());
		requireNoOverlap(stay, id);

		PriceBreakdown price = priceFor(room, stay, r.getGuest().isVip());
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

	//ignoredReservationId is the reservation being edited, null if new
	private void requireNoOverlap(StayDetails stay, Long ignoredReservationId) {
		boolean taken = reservations.overlapping(stay.roomId(), stay.checkIn(), stay.checkOut()).stream()
				.anyMatch(x -> ignoredReservationId == null || !x.getId().equals(ignoredReservationId));
		if (taken)
			throw new IllegalStateException("Room is not available for these dates");
	}

	private PriceBreakdown priceFor(Room room, StayDetails stay, boolean vip) {
		return pricing.calculatePrice(room, stay.checkIn(), stay.checkOut(), stay.guestCount(), stay.breakfast(),
				stay.parking(), stay.airportTransfer(), stay.promoCode(), vip);
	}

	private Reservation newReservation(Guest guest, Room room, StayDetails stay, PriceBreakdown price,
									   boolean hasDeposit, LocalDateTime now) {
		Reservation r = new Reservation();
		r.setCode("RSV-" + now.format(CODE_TIME) + "-" + (reservations.count() + 1));
		r.setGuest(guest);
		applyStay(r, room, stay, price);
		r.setPaidAmount(BigDecimal.ZERO);
		r.setPaymentStatus(PaymentStatus.UNPAID);
		r.setStatus(hasDeposit ? ReservationStatus.CONFIRMED : ReservationStatus.PENDING);
		r.setCreatedAt(now);
		r.setUpdatedAt(now);
		return r;
	}

	private void applyStay(Reservation r, Room room, StayDetails stay, PriceBreakdown price) {
		r.setRoom(room);
		r.setCheckInDate(stay.checkIn());
		r.setCheckOutDate(stay.checkOut());
		r.setAdults(stay.adults());
		r.setChildren(stay.children());
		r.setBreakfast(stay.breakfast());
		r.setParking(stay.parking());
		r.setAirportTransfer(stay.airportTransfer());
		r.setSpecialRequests(StringsHelper.clean(stay.specialRequests()));
		r.setSource(stay.source());
		r.setRoomAmount(price.roomAmount());
		r.setExtrasAmount(price.extras());
		r.setDiscountAmount(price.discount());
		r.setTotalAmount(price.total());
	}

	private String describeChanges(Reservation r, Room newRoom, StayDetails stay, PriceBreakdown price) {
		return "room=" + r.getRoom().getNumber() + "->" + newRoom.getNumber() + ", dates=" + r.getCheckInDate() + "/"
				+ r.getCheckOutDate() + "->" + stay.checkIn() + "/" + stay.checkOut() + ", total="
				+ r.getTotalAmount() + "->" + price.total();
	}

	public Reservation cancelReservation(Long id, String reason, boolean waiveFee, boolean refund, String actor,
										 boolean notifyGuest) {

		Reservation r = getReservation(id);
		requireCancellable(r, reason);

		BigDecimal fee = waiveFee ? BigDecimal.ZERO : cancellationFee(r);
		BigDecimal refundAmount = refundDue(r, fee);
		if (refund && refundAmount.compareTo(BigDecimal.ZERO) > 0)
			paymentService.refundOnCancellation(r, refundAmount);

		r.setStatus(ReservationStatus.CANCELLED);
		r.setUpdatedAt(LocalDateTime.now());
		reservations.save(r);

		audit.record("RESERVATION", id, "CANCELLED", actor,
				"reason=" + reason.trim() + ", fee=" + fee + ", refund=" + refundAmount);
		if (notifyGuest)
			audit.queueEmail(r.getGuest().getEmail(), "Reservation cancelled",
					"Cancellation fee EUR " + fee + ", refund EUR " + refundAmount);
		return r;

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

	public Reservation checkIn(Long id, int actualAdults, int actualChildren, String documentNumber,
							   boolean roomInspected, String notes, String actor, boolean sendWelcome) {

		Reservation r = getReservation(id);
		if (r.getStatus() != ReservationStatus.CONFIRMED)
			throw new IllegalStateException("Only confirmed reservations can check in");
		if (!LocalDate.now().equals(r.getCheckInDate()))
			throw new IllegalStateException("Check-in is allowed only on arrival date");
		if (actualAdults < 1 || actualAdults + actualChildren > r.getRoom().getCapacity())
			throw new IllegalArgumentException("Invalid guest count");
		if (documentNumber == null || documentNumber.trim().length() < 5)
			throw new IllegalArgumentException("Identity document is required");
		if (!roomInspected || !r.getRoom().isClean())
			throw new IllegalStateException("Room must be inspected and clean");

		r.setAdults(actualAdults);
		r.setChildren(actualChildren);
		r.getGuest().setDocumentNumber(documentNumber.trim());
		r.setStatus(ReservationStatus.CHECKED_IN);
		r.setActualCheckIn(LocalDateTime.now());
		r.setUpdatedAt(LocalDateTime.now());
		reservations.save(r);
		roomService.markRoomDirty(r.getRoom());
		audit.record("RESERVATION", id, "CHECKED_IN", actor,
				"guests=" + (actualAdults + actualChildren) + ", notes=" + StringsHelper.clean(notes));
		if (sendWelcome)
			audit.queueEmail(r.getGuest().getEmail(), "Welcome",
					"Welcome to our hotel. Room " + r.getRoom().getNumber());
		return r;

	}

	public Reservation checkOut(Long id, BigDecimal minibar, BigDecimal damages, BigDecimal lateFee,
								String paymentMethod, String paymentReference, String actor, boolean emailInvoice) {

		Reservation r = getReservation(id);
		if (r.getStatus() != ReservationStatus.CHECKED_IN)
			throw new IllegalStateException("Only checked-in reservations can check out");
		if (minibar == null || minibar.signum() < 0 || damages == null || damages.signum() < 0 || lateFee == null
				|| lateFee.signum() < 0)
			throw new IllegalArgumentException("Charges cannot be negative");
		BigDecimal charges = minibar.add(damages).add(lateFee);
		r.setTotalAmount(r.getTotalAmount().add(charges));
		BigDecimal balance = r.getTotalAmount().subtract(r.getPaidAmount());
		if (balance.signum() > 0)
			paymentService.receivePayment(r, balance, paymentMethod, paymentReference, actor);
		r.setStatus(ReservationStatus.CHECKED_OUT);
		r.setActualCheckOut(LocalDateTime.now());
		r.setUpdatedAt(LocalDateTime.now());
		r.getGuest().setStays(r.getGuest().getStays() + 1);
		r.getGuest().setLoyaltyPoints(r.getGuest().getLoyaltyPoints() + r.getTotalAmount().intValue() / 10);
		reservations.save(r);
		roomService.markRoomDirty(r.getRoom());
		audit.record("RESERVATION", id, "CHECKED_OUT", actor,
				"extra charges=" + charges + ", total=" + r.getTotalAmount());
		if (emailInvoice)
			audit.queueEmail(r.getGuest().getEmail(), "Invoice " + r.getCode(),
					"Total EUR " + r.getTotalAmount() + ", paid EUR " + r.getPaidAmount());
		return r;

	}

	public Reservation getReservation(Long id) {
		return reservations.findById(id).orElseThrow(() -> new IllegalArgumentException("Reservation not found"));

	}

	public List<Reservation> allReservations() {
		return reservations.findAllByOrderByCheckInDateDesc();

	}

}