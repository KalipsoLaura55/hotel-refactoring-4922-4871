package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.service.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class GuestController {

    private final GuestService guestService;

    public GuestController(GuestService guestService) {
        this.guestService = guestService;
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

}