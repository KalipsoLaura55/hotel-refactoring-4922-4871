package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.service.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
public class AuditController {

    private final AuditLog audit;

    public AuditController(AuditLog audit) {
        this.audit = audit;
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
}