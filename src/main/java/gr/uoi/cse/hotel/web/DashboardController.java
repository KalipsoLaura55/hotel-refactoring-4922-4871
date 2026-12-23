package gr.uoi.cse.hotel.web;

import gr.uoi.cse.hotel.service.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
public class DashboardController {

    private final ReservationService reservationService;
    private final RoomService roomService;
    private final GuestService guestService;

    public DashboardController(ReservationService reservationService, RoomService roomService, GuestService guestService) {
        this.reservationService = reservationService;
        this.roomService = roomService;
        this.guestService = guestService;
    }

    @GetMapping("/")
    public String dashboard(Model m) {
        m.addAttribute("reservations", reservationService.allReservations());
        m.addAttribute("rooms", roomService.allRooms());
        m.addAttribute("guests", guestService.allGuests());
        return "dashboard";

    }

}