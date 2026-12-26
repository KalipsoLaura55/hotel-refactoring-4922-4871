package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;
import org.junit.jupiter.api.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HotelManagerTest {

	RoomRepository rooms = mock(RoomRepository.class);
	GuestRepository guests = mock(GuestRepository.class);
	ReservationRepository reservations = mock(ReservationRepository.class);
	PaymentRepository payments = mock(PaymentRepository.class);
	EventRepository events = mock(EventRepository.class);
	ReservationService manager;
	PricingCalculator pricing = new PricingCalculator();
	AuditLog audit;

	PaymentService paymentService;
	ReportService reportService;
	RoomService roomService;
	GuestService guestService;
	StayService stayService;
	CancellationService cancellationService;

	Room room;
	Guest guest;

	@BeforeEach
	void setup() {
		audit = new AuditLog(events);
		roomService = new RoomService(rooms, audit);
		guestService = new GuestService(guests, audit);
		paymentService = new PaymentService(payments, reservations, audit);
		reportService = new ReportService(reservations, audit);
		manager = new ReservationService(roomService, guestService, reservations, paymentService, audit, pricing);
		stayService = new StayService(manager, reservations, roomService, guestService, paymentService, audit);
		cancellationService = new CancellationService(manager, reservations, paymentService, audit);
		room = new Room("102", RoomType.DOUBLE, 2, new BigDecimal("100"));
		guest = new Guest("Maria", "Doe", "maria@example.com", "6900000000", "Greece", "AA123");
		when(rooms.findById(1L)).thenReturn(Optional.of(room));
		when(guests.findById(1L)).thenReturn(Optional.of(guest));
		when(reservations.overlapping(anyLong(), any(), any())).thenReturn(List.of());
		when(reservations.save(any())).thenAnswer(x -> x.getArgument(0));
		when(guests.save(any())).thenAnswer(x -> x.getArgument(0));
		when(payments.save(any())).thenAnswer(x -> x.getArgument(0));

	}

	@Test
	void rejectsDepartureBeforeArrival() {
		IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> manager.quoteReservation(StayDetails.forQuote(1L,
				LocalDate.of(2027, 1, 4), LocalDate.of(2027, 1, 3), 1, 0, false, false, false, null), false));
		assertTrue(e.getMessage().contains("Check-out"));

	}

	@Test
	void rejectsCapacityOverflow() {
		assertThrows(IllegalArgumentException.class, () -> manager.quoteReservation(StayDetails.forQuote(1L, LocalDate.of(2027, 1, 4),
				LocalDate.of(2027, 1, 6), 2, 1, false, false, false, null), false));

	}

	@Test
	void calculatesTwoOrdinaryWeekNights() {
		BigDecimal result = manager.quoteReservation(StayDetails.forQuote(1L, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 3), 1, 0,
				false, false, false, null), false);
		assertEquals(new BigDecimal("200.00"), result);

	}

	@Test
	void addsBreakfastPerPersonPerNight() {
		BigDecimal result = manager.quoteReservation(StayDetails.forQuote(1L, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 3), 2, 0, true,
				false, false, null), false);
		assertEquals(new BigDecimal("248.00"), result);

	}

	@Test
	void appliesVipDiscountToRoomAndExtras() {
		BigDecimal result = manager.quoteReservation(StayDetails.forQuote(1L, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 3), 1, 0, true,
				false, false, null), true);
		assertEquals(new BigDecimal("201.60"), result);

	}

	@Test
	void includesFridayWeekendSurcharge() {
		BigDecimal result = manager.quoteReservation(StayDetails.forQuote(1L, LocalDate.of(2027, 2, 5), LocalDate.of(2027, 2, 6), 1, 0,
				false, false, false, null), false);
		assertEquals(new BigDecimal("115.00"), result);

	}

	@Test
	void detectsOverlappingReservation() {
		when(reservations.overlapping(anyLong(), any(), any())).thenReturn(List.of(new Reservation()));
		assertThrows(IllegalStateException.class,
				() -> manager.createReservation(1L, new StayDetails(1L, LocalDate.now().plusDays(5), LocalDate.now().plusDays(7), 1, 0,
						false, false, false, null, "DIRECT", null), BigDecimal.ZERO, "CARD", "test", false));

	}

	@Test
	void createsPendingReservationWithoutDeposit() {
		Reservation result = manager.createReservation(1L, new StayDetails(1L, LocalDate.now().plusDays(30),
						LocalDate.now().plusDays(32), 1, 0, false, false, false, "quiet", "DIRECT", null), BigDecimal.ZERO,
				"CARD", "test", true);
		assertEquals(ReservationStatus.PENDING, result.getStatus());
		assertEquals(PaymentStatus.UNPAID, result.getPaymentStatus());
		assertEquals(BigDecimal.ZERO, result.getPaidAmount());
		assertEquals(1, audit.queuedEmails().size());
		verify(events).save(any(HotelEvent.class));

	}

	@Test
	void paymentConfirmsPendingReservation() {
		Reservation r = reservation(ReservationStatus.PENDING, new BigDecimal("200"));
		when(reservations.findById(5L)).thenReturn(Optional.of(r));
		paymentService.recordPayment(5L, new BigDecimal("50"), "CARD", "TX-1", "test", false);
		assertEquals(ReservationStatus.CONFIRMED, r.getStatus());
		assertEquals(PaymentStatus.PARTIALLY_PAID, r.getPaymentStatus());
		assertEquals(new BigDecimal("50"), r.getPaidAmount());

	}

	@Test
	void fullPaymentMarksReservationPaid() {
		Reservation r = reservation(ReservationStatus.CONFIRMED, new BigDecimal("200"));
		r.setPaidAmount(new BigDecimal("50"));
		when(reservations.findById(5L)).thenReturn(Optional.of(r));
		paymentService.recordPayment(5L, new BigDecimal("150"), "CASH", "RCPT-1", "test", false);
		assertEquals(PaymentStatus.PAID, r.getPaymentStatus());

	}

	@Test
	void cannotCancelCheckedInStay() {
		Reservation r = reservation(ReservationStatus.CHECKED_IN, new BigDecimal("200"));
		when(reservations.findById(5L)).thenReturn(Optional.of(r));
		assertThrows(IllegalStateException.class,
				() -> cancellationService.cancelReservation(5L, "changed plans", false, true, "test", false));

	}

	@Test
	void cancellationRequiresMeaningfulReason() {
		Reservation r = reservation(ReservationStatus.CONFIRMED, new BigDecimal("200"));
		when(reservations.findById(5L)).thenReturn(Optional.of(r));
		assertThrows(IllegalArgumentException.class,
				() -> cancellationService.cancelReservation(5L, "no", false, true, "test", false));

	}

	@Test
	void checkoutAddsChargesAndLoyaltyPoints() {
		Reservation r = reservation(ReservationStatus.CHECKED_IN, new BigDecimal("200"));
		r.setPaidAmount(new BigDecimal("200"));
		r.setPaymentStatus(PaymentStatus.PAID);
		when(reservations.findById(5L)).thenReturn(Optional.of(r));
		stayService.checkOut(5L, new ExtraCharges(new BigDecimal("10"), BigDecimal.ZERO, new BigDecimal("5")), "CARD",
				"OUT-1", "test", false);
		assertEquals(new BigDecimal("215"), r.getTotalAmount());
		assertEquals(ReservationStatus.CHECKED_OUT, r.getStatus());
		assertEquals(1, guest.getStays());
		assertEquals(21, guest.getLoyaltyPoints());
	}

	@Test
	void reportRejectsReversedPeriod() {
		assertThrows(IllegalArgumentException.class, () -> reportService.managementReport(new ReportRequest(LocalDate.of(2027, 2, 2), LocalDate.of(2027, 2, 1), false, true, "TEXT")));
	}

	private Reservation reservation(ReservationStatus status, BigDecimal total) {
		Reservation r = new Reservation();
		r.setGuest(guest);
		r.setRoom(room);
		r.setCode("RSV-X");
		r.setStatus(status);
		r.setPaymentStatus(PaymentStatus.UNPAID);
		r.setPaidAmount(BigDecimal.ZERO);
		r.setTotalAmount(total);
		r.setRoomAmount(total);
		r.setCheckInDate(LocalDate.now().plusDays(10));
		r.setCheckOutDate(LocalDate.now().plusDays(12));
		return r;

	}

}
