package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.service.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.math.BigDecimal;
import java.time.LocalDate;

@Controller
public class HotelController {

	private final AuditLog audit;
	private final ReservationService manager;
	private final GuestService guestService;
	private final PaymentService paymentService;
	private final ReportService reportService;
	private final RoomService roomService;

	public HotelController(ReservationService m, AuditLog audit, GuestService guestService, PaymentService paymentService,
						   ReportService reportService, RoomService roomService) {
		manager = m;
		this.audit = audit;
		this.guestService = guestService;
		this.paymentService = paymentService;
		this.reportService = reportService;
		this.roomService = roomService;
	}

	@GetMapping("/")
	public String dashboard(Model m) {
		m.addAttribute("reservations", manager.allReservations());
		m.addAttribute("rooms", roomService.allRooms());
		m.addAttribute("guests", guestService.allGuests());
		return "dashboard";

	}

	@GetMapping("/reservations")
	public String reservations(@RequestParam(required = false) String query,
							   @RequestParam(defaultValue = "ALL") String status,
							   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
							   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
							   @RequestParam(defaultValue = "ALL") String source, @RequestParam(defaultValue = "false") boolean unpaidOnly,
							   Model m) {
		m.addAttribute("reservations", manager.searchReservations(query, status, from, to, source, unpaidOnly));
		m.addAttribute("statuses", ReservationStatus.values());
		return "reservations";

	}

	@GetMapping("/reservations/new")
	public String newReservation(Model m) {
		addReservationChoices(m);
		return "reservation-form";

	}

	@PostMapping("/reservations")
	public String create(@RequestParam Long guestId, @RequestParam Long roomId,
						 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
						 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut, @RequestParam int adults,
						 @RequestParam(defaultValue = "0") int children, @RequestParam(defaultValue = "false") boolean breakfast,
						 @RequestParam(defaultValue = "false") boolean parking,
						 @RequestParam(defaultValue = "false") boolean airportTransfer,
						 @RequestParam(required = false) String specialRequests, @RequestParam String source,
						 @RequestParam(required = false) String promoCode, @RequestParam(defaultValue = "0") BigDecimal deposit,
						 @RequestParam(defaultValue = "CARD") String paymentMethod,
						 @RequestParam(defaultValue = "reception") String actor,
						 @RequestParam(defaultValue = "true") boolean sendConfirmation, RedirectAttributes f) {
		try {
			StayDetails stay = new StayDetails(roomId, checkIn, checkOut, adults, children, breakfast, parking,
					airportTransfer, specialRequests, source, promoCode);
			Reservation r = manager.createReservation(guestId, stay, deposit, paymentMethod, actor, sendConfirmation);
			f.addFlashAttribute("message", "Reservation " + r.getCode() + " created");
			return "redirect:/reservations/" + r.getId();

		} catch (RuntimeException e) {
			f.addFlashAttribute("error", e.getMessage());
			return "redirect:/reservations/new";

		}

	}

	@GetMapping("/reservations/{id}")
	public String reservation(@PathVariable Long id, Model m) {
		m.addAttribute("reservation", manager.getReservation(id));
		m.addAttribute("payments", paymentService.findByReservation(id));
		return "reservation-detail";

	}

	@GetMapping("/reservations/{id}/edit")
	public String edit(@PathVariable Long id, Model m) {
		m.addAttribute("reservation", manager.getReservation(id));
		addReservationChoices(m);
		return "reservation-form";

	}

	@PostMapping("/reservations/{id}")
	public String update(@PathVariable Long id, @RequestParam Long roomId,
						 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
						 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut, @RequestParam int adults,
						 @RequestParam(defaultValue = "0") int children, @RequestParam(defaultValue = "false") boolean breakfast,
						 @RequestParam(defaultValue = "false") boolean parking,
						 @RequestParam(defaultValue = "false") boolean airportTransfer,
						 @RequestParam(required = false) String specialRequests, @RequestParam String source,
						 @RequestParam(required = false) String promoCode, @RequestParam(defaultValue = "reception") String actor,
						 @RequestParam(defaultValue = "true") boolean notifyGuest, RedirectAttributes f) {
		try {
			StayDetails stay = new StayDetails(roomId, checkIn, checkOut, adults, children, breakfast, parking,
					airportTransfer, specialRequests, source, promoCode);
			manager.updateReservation(id, stay, actor, notifyGuest);
			f.addFlashAttribute("message", "Reservation updated");
			return "redirect:/reservations/" + id;

		} catch (RuntimeException e) {
			f.addFlashAttribute("error", e.getMessage());
			return "redirect:/reservations/" + id + "/edit";

		}

	}

	@PostMapping("/reservations/{id}/cancel")
	public String cancel(@PathVariable Long id, @RequestParam String reason,
						 @RequestParam(defaultValue = "false") boolean waiveFee, @RequestParam(defaultValue = "true") boolean refund,
						 @RequestParam(defaultValue = "reception") String actor,
						 @RequestParam(defaultValue = "true") boolean notifyGuest, RedirectAttributes f) {
		try {
			manager.cancelReservation(id, reason, waiveFee, refund, actor, notifyGuest);
			f.addFlashAttribute("message", "Reservation cancelled");

		} catch (RuntimeException e) {
			f.addFlashAttribute("error", e.getMessage());

		}
		return "redirect:/reservations/" + id;

	}

	@PostMapping("/reservations/{id}/check-in")
	public String checkIn(@PathVariable Long id, @RequestParam int actualAdults,
						  @RequestParam(defaultValue = "0") int actualChildren, @RequestParam String documentNumber,
						  @RequestParam(defaultValue = "false") boolean roomInspected, @RequestParam(required = false) String notes,
						  @RequestParam(defaultValue = "reception") String actor,
						  @RequestParam(defaultValue = "true") boolean sendWelcome, RedirectAttributes f) {
		try {
			CheckInDetails details = new CheckInDetails(actualAdults, actualChildren, documentNumber, roomInspected, notes);
			manager.checkIn(id, details, actor, sendWelcome);
			f.addFlashAttribute("message", "Guest checked in");

		} catch (RuntimeException e) {
			f.addFlashAttribute("error", e.getMessage());

		}
		return "redirect:/reservations/" + id;

	}

	@PostMapping("/reservations/{id}/check-out")
	public String checkOut(@PathVariable Long id, @RequestParam(defaultValue = "0") BigDecimal minibar,
						   @RequestParam(defaultValue = "0") BigDecimal damages, @RequestParam(defaultValue = "0") BigDecimal lateFee,
						   @RequestParam(defaultValue = "CARD") String paymentMethod, @RequestParam String paymentReference,
						   @RequestParam(defaultValue = "reception") String actor,
						   @RequestParam(defaultValue = "true") boolean emailInvoice, RedirectAttributes f) {
		try {
			ExtraCharges charges = new ExtraCharges(minibar, damages, lateFee);
			manager.checkOut(id, charges, paymentMethod, paymentReference, actor, emailInvoice);
			f.addFlashAttribute("message", "Guest checked out");

		} catch (RuntimeException e) {
			f.addFlashAttribute("error", e.getMessage());

		}
		return "redirect:/reservations/" + id;

	}

	@PostMapping("/reservations/{id}/payments")
	public String payment(@PathVariable Long id, @RequestParam BigDecimal amount, @RequestParam String method,
						  @RequestParam String reference, @RequestParam(defaultValue = "reception") String actor,
						  @RequestParam(defaultValue = "true") boolean sendReceipt, RedirectAttributes f) {
		try {
			paymentService.recordPayment(id, amount, method, reference, actor, sendReceipt);
			f.addFlashAttribute("message", "Payment recorded");

		} catch (RuntimeException e) {
			f.addFlashAttribute("error", e.getMessage());

		}
		return "redirect:/reservations/" + id;

	}

	@GetMapping("/quote")
	public String quote(@RequestParam(required = false) Long roomId,
						@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkIn,
						@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate checkOut,
						@RequestParam(defaultValue = "1") int adults, @RequestParam(defaultValue = "0") int children,
						@RequestParam(defaultValue = "false") boolean breakfast,
						@RequestParam(defaultValue = "false") boolean parking,
						@RequestParam(defaultValue = "false") boolean transfer, @RequestParam(required = false) String promoCode,
						@RequestParam(defaultValue = "false") boolean vip, Model m) {
		m.addAttribute("rooms", roomService.activeRooms());
		if (roomId != null)
			try {
				StayDetails stay = StayDetails.forQuote(roomId, checkIn, checkOut, adults, children, breakfast, parking,
						transfer, promoCode);
				m.addAttribute("quote", manager.quoteReservation(stay, vip));

			} catch (RuntimeException e) {
				m.addAttribute("error", e.getMessage());

			}
		return "quote";

	}

	@GetMapping("/guests")
	public String guests(Model m) {
		m.addAttribute("guests", guestService.allGuests());
		return "guests";

	}

	@GetMapping("/guests/new")
	public String newGuest() {
		return "guest-form";

	}

	@GetMapping("/guests/{id}/edit")
	public String editGuest(@PathVariable Long id, Model m) {
		m.addAttribute("guest", guestService.getGuest(id));
		return "guest-form";

	}

	@PostMapping("/guests")
	public String createGuest(@RequestParam String firstName, @RequestParam String lastName, @RequestParam String email,
							  @RequestParam(required = false) String phone, @RequestParam String country,
							  @RequestParam(required = false) String documentNumber, @RequestParam(defaultValue = "false") boolean vip,
							  @RequestParam(defaultValue = "reception") String actor,
							  @RequestParam(defaultValue = "true") boolean sendWelcome, RedirectAttributes f) {
		try {
			GuestDetails details = new GuestDetails(firstName, lastName, email, phone, country, documentNumber, vip);
			guestService.createGuest(details, actor, sendWelcome);
			f.addFlashAttribute("message", "Guest created");
			return "redirect:/guests";

		} catch (RuntimeException e) {
			f.addFlashAttribute("error", e.getMessage());
			return "redirect:/guests/new";

		}

	}

	@PostMapping("/guests/{id}")
	public String updateGuest(@PathVariable Long id, @RequestParam String firstName, @RequestParam String lastName,
							  @RequestParam String email, @RequestParam(required = false) String phone, @RequestParam String country,
							  @RequestParam(required = false) String documentNumber, @RequestParam(defaultValue = "false") boolean vip,
							  @RequestParam(defaultValue = "reception") String actor,
							  @RequestParam(defaultValue = "true") boolean sendNotice, RedirectAttributes f) {
		try {
			GuestDetails details = new GuestDetails(firstName, lastName, email, phone, country, documentNumber, vip);
			guestService.updateGuest(id, details, actor, sendNotice);
			f.addFlashAttribute("message", "Guest updated");
			return "redirect:/guests";

		} catch (RuntimeException e) {
			f.addFlashAttribute("error", e.getMessage());
			return "redirect:/guests/" + id + "/edit";

		}

	}

	@PostMapping("/rooms/{id}/clean")
	public String clean(@PathVariable Long id, @RequestParam(defaultValue = "false") boolean inspected,
						@RequestParam(defaultValue = "housekeeping") String employee, RedirectAttributes f) {
		try {
			roomService.markRoomClean(id, inspected, employee);
			f.addFlashAttribute("message", "Room marked clean");

		} catch (RuntimeException e) {
			f.addFlashAttribute("error", e.getMessage());

		}
		return "redirect:/";

	}

	@GetMapping("/reports")
	public String reports() {
		return "reports";

	}

	@GetMapping("/reports/export")
	public ResponseEntity<String> report(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
										 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
										 @RequestParam(defaultValue = "false") boolean includeCancelled,
										 @RequestParam(defaultValue = "true") boolean details, @RequestParam(defaultValue = "TEXT") String format) {
		ReportRequest request = new ReportRequest(from, to, includeCancelled, details, format);
		String data = reportService.managementReport(request);

		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION,
						"attachment;filename=hotel-report." + (request.isCsv() ? "csv" : "txt"))
				.contentType(MediaType.TEXT_PLAIN).body(data);

	}

	@GetMapping("/events")
	public String events(Model m) {
		m.addAttribute("events", audit.recentEvents());
		return "events";

	}

	@GetMapping("/outbox")
	public String outbox(Model m) {
		m.addAttribute("messages", audit.queuedEmails());
		return "outbox";

	}

	@PostMapping("/outbox/clear")
	public String clear() {
		audit.clearOutbox();
		return "redirect:/outbox";

	}

	private void addReservationChoices(Model m) {
		m.addAttribute("rooms", roomService.activeRooms());
		m.addAttribute("guests", guestService.allGuests());

	}

}
