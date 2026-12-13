package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.Guest;
import gr.uoi.cse.hotel.repository.GuestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class GuestService {

    private static final String EMAIL_REGEX = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$";
    private static final String PHONE_REGEX = "[+0-9 ()-]{7,25}";

    private final GuestRepository guests;
    private final AuditLog audit;

    private GuestService(GuestRepository guests, AuditLog audit){
        this.guests = guests;
        this.audit = audit;
    }

    public Guest createGuest(String firstName, String lastName, String email, String phone, String country,
                             String documentNumber, boolean vip, String actor, boolean sendWelcome) {
        failIfAny(validate(firstName, lastName, email, phone, country, null));

        Guest g = new Guest(firstName.trim(), lastName.trim(), email.trim().toLowerCase(), StringsHelper.clean(phone), country.trim(),
                StringsHelper.clean(documentNumber));
        g.setVip(vip);
        g = guests.save(g);
        audit.record("GUEST", g.getId(), "CREATED", actor, "email=" + g.getEmail() + ", vip=" + vip);
        if (sendWelcome)
            audit.queueEmail(g.getEmail(), "Welcome", "Welcome " + g.getFirstName());
        return g;
    }

    public Guest updateGuest(Long id, String firstName, String lastName, String email, String phone, String country,
                             String documentNumber, boolean vip, String actor, boolean sendNotice) {
        Guest g = getGuest(id);
        failIfAny(validate(firstName, lastName, email, phone, country, id));

        String changes = g.getEmail() + "->" + email;
        g.setFirstName(firstName.trim());
        g.setLastName(lastName.trim());
        g.setEmail(email.trim().toLowerCase());
        g.setPhone(StringsHelper.clean(phone));
        g.setCountry(country.trim());
        g.setDocumentNumber(StringsHelper.clean(documentNumber));
        g.setVip(vip);
        guests.save(g);
        audit.record("GUEST", id, "UPDATED", actor, changes);
        if (sendNotice)
            audit.queueEmail(g.getEmail(), "Profile updated", "Your guest profile was updated");
        return g;
    }

    public Guest getGuest(Long id){
        return guests.findById(id).orElseThrow(() -> new IllegalArgumentException("Guest not found"));
    }

    public List<Guest> allGuests(){
        return guests.findAllByOrderByLastNameAscFirstNameAsc();
    }

    public List<String> validate(String firstName, String lastName, String email,
                                 String phone, String country, Long ownId){

        List<String> errors = new ArrayList<>();
        if (firstName == null || firstName.trim().length() < 2)
            errors.add("First name must contain at least 2 characters");
        if (lastName == null || lastName.trim().length() < 2)
            errors.add("Last name must contain at least 2 characters");
        if (email == null || !email.matches(EMAIL_REGEX))
            errors.add("Valid email is required");
        if (email != null && isEmailTakenByAnotherGuest(email, ownId))
            errors.add("Email already registered");
        if (phone != null && !phone.isBlank() && !phone.matches(PHONE_REGEX))
            errors.add("Invalid phone");
        if (country == null || country.isBlank())
            errors.add("Country is required");
        return errors;
    }

    public boolean isEmailTakenByAnotherGuest(String email, Long ownId){
        return guests.findByEmailIgnoreCase(email.trim()).filter(existing -> ownId == null ||
                !ownId.equals(existing.getId())).isPresent();
    }

    public void failIfAny(List<String> errors){
        if (!errors.isEmpty())
            throw new IllegalArgumentException(String.join(";", errors));
    }

}

