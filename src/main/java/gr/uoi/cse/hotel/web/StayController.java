package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.service.*;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.math.BigDecimal;

@Controller
public class StayController {

    private final StayService stayService;

    public StayController(StayService stayService) {
        this.stayService = stayService;
    }

    @PostMapping("/reservations/{id}/check-in")
    public String checkIn(@PathVariable Long id, @RequestParam int actualAdults,
                          @RequestParam(defaultValue = "0") int actualChildren, @RequestParam String documentNumber,
                          @RequestParam(defaultValue = "false") boolean roomInspected, @RequestParam(required = false) String notes,
                          @RequestParam(defaultValue = "reception") String actor,
                          @RequestParam(defaultValue = "true") boolean sendWelcome, RedirectAttributes f) {
        try {
            CheckInDetails details = new CheckInDetails(actualAdults, actualChildren, documentNumber, roomInspected, notes);
            stayService.checkIn(id, details, actor, sendWelcome);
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
            stayService.checkOut(id, charges, paymentMethod, paymentReference, actor, emailInvoice);
            f.addFlashAttribute("message", "Guest checked out");

        } catch (RuntimeException e) {
            f.addFlashAttribute("error", e.getMessage());

        }
        return "redirect:/reservations/" + id;

    }

}