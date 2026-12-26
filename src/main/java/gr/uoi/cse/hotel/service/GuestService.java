package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.Guest;
import gr.uoi.cse.hotel.repository.GuestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
@Transactional
public class GuestService {

    private static final String EMAIL_REGEX = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$";
    private static final String PHONE_REGEX = "[+0-9 ()-]{7,25}";

    private final GuestRepository guests;
    private final AuditLog audit;

    public GuestService(GuestRepository guests, AuditLog audit) {
        this.guests = guests;
        this.audit = audit;
    }

    public Guest createGuest(GuestDetails details, String actor, boolean sendWelcome) {
        Validation.failIfAny(validate(details, null));

        Guest guest = new Guest(details.firstName().trim(), details.lastName().trim(), details.email().trim().toLowerCase(),
                StringsHelper.clean(details.phone()), details.country().trim(), StringsHelper.clean(details.documentNumber()));
        guest.setVip(details.vip());
        guest = guests.save(guest);

        audit.record("GUEST", guest.getId(), "CREATED", actor, "email=" + guest.getEmail() + ", vip=" + details.vip());
        if (sendWelcome)
            audit.queueEmail(guest.getEmail(), "Welcome", "Welcome " + guest.getFirstName());
        return guest;
    }

    public Guest updateGuest(Long id, GuestDetails details, String actor, boolean sendNotice) {
        Guest guest = getGuest(id);
        Validation.failIfAny(validate(details, id));

        String changes = guest.getEmail() + "->" + details.email();
        guest.setFirstName(details.firstName().trim());
        guest.setLastName(details.lastName().trim());
        guest.setEmail(details.email().trim().toLowerCase());
        guest.setPhone(StringsHelper.clean(details.phone()));
        guest.setCountry(details.country().trim());
        guest.setDocumentNumber(StringsHelper.clean(details.documentNumber()));
        guest.setVip(details.vip());
        guests.save(guest);

        audit.record("GUEST", id, "UPDATED", actor, changes);
        if (sendNotice)
            audit.queueEmail(guest.getEmail(), "Profile updated", "Your guest profile was updated");
        return guest;
    }

    // ownId is the id of the guest being edited, null if new
    private List<String> validate(GuestDetails details, Long ownId) {
        List<String> errors = new ArrayList<>();
        if (details.firstName() == null || details.firstName().trim().length() < 2)
            errors.add("First name must contain at least 2 characters");
        if (details.lastName() == null || details.lastName().trim().length() < 2)
            errors.add("Last name must contain at least 2 characters");
        if (details.email() == null || !details.email().matches(EMAIL_REGEX))
            errors.add("Valid email is required");
        if (details.email() != null && isEmailTakenByAnotherGuest(details.email(), ownId))
            errors.add("Email already registered");
        if (details.phone() != null && !details.phone().isBlank() && !details.phone().matches(PHONE_REGEX))
            errors.add("Invalid phone");
        if (details.country() == null || details.country().isBlank())
            errors.add("Country is required");
        return errors;
    }

    public Guest getGuest(Long id) {
        return guests.findById(id).orElseThrow(() -> new IllegalArgumentException("Guest not found"));
    }

    public List<Guest> allGuests() {
        return guests.findAllByOrderByLastNameAscFirstNameAsc();
    }

    private boolean isEmailTakenByAnotherGuest(String email, Long ownId) {
        return guests.findByEmailIgnoreCase(email.trim())
                .filter(existing -> ownId == null || !ownId.equals(existing.getId())).isPresent();
    }

    public void recordCompletedStay(Guest guest, BigDecimal totalPaid) {
        guest.setStays(guest.getStays() + 1);
        guest.setLoyaltyPoints(guest.getLoyaltyPoints() + loyaltyPointsFor(totalPaid));
    }

    private int loyaltyPointsFor(BigDecimal total) {
        return total.intValue() / 10;
    }

}