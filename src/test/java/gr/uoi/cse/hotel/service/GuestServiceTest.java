package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;
import org.junit.jupiter.api.*;
import java.util.*;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GuestServiceTest {

    GuestRepository guests = mock(GuestRepository.class);
    EventRepository events = mock(EventRepository.class);
    AuditLog audit;
    GuestService service;

    @BeforeEach
    void setup() {
        audit = new AuditLog(events);
        service = new GuestService(guests, audit);
        when(guests.save(any())).thenAnswer(x -> x.getArgument(0));
    }

    // ---- createGuest ----

    @Test
    void createTrimsFieldsAndLowercasesEmail() {
        GuestDetails d = new GuestDetails("  Maria ", " Doe ", "Maria@Example.COM", " 6900000000 ", " Greece ",
                " AA123 ", true);

        Guest g = service.createGuest(d, "test", true);

        assertEquals("Maria", g.getFirstName());
        assertEquals("Doe", g.getLastName());
        assertEquals("maria@example.com", g.getEmail());
        assertEquals("6900000000", g.getPhone());
        assertEquals("Greece", g.getCountry());
        assertEquals("AA123", g.getDocumentNumber());
        assertTrue(g.isVip());
        verify(guests).save(any(Guest.class));
        verify(events).save(any(HotelEvent.class));
    }

    @Test
    void createQueuesWelcomeEmailOnlyWhenRequested() {
        service.createGuest(valid(), "test", true);
        assertEquals(1, audit.queuedEmails().size());
        assertTrue(audit.queuedEmails().get(0).contains("SUBJECT=Welcome"));
        assertTrue(audit.queuedEmails().get(0).contains("Welcome Maria"));

        audit.clearOutbox();
        service.createGuest(valid(), "test", false);
        assertTrue(audit.queuedEmails().isEmpty());
    }

    @Test
    void blankOptionalFieldsAreStoredAsNull() {
        GuestDetails d = new GuestDetails("Maria", "Doe", "maria@example.com", "   ", "Greece", "  ", false);

        Guest g = service.createGuest(d, "test", false);

        assertNull(g.getPhone());
        assertNull(g.getDocumentNumber());
    }

    @Test
    void createRejectsEachInvalidFieldWithItsMessage() {
        assertCreateFails("First name must contain at least 2 characters",
                details("M", "Doe", "maria@example.com", "6900000000", "Greece"));
        assertCreateFails("Last name must contain at least 2 characters",
                details("Maria", " D ", "maria@example.com", "6900000000", "Greece"));
        assertCreateFails("Valid email is required",
                details("Maria", "Doe", "not-an-email", "6900000000", "Greece"));
        assertCreateFails("Invalid phone", details("Maria", "Doe", "maria@example.com", "abc", "Greece"));
        assertCreateFails("Country is required", details("Maria", "Doe", "maria@example.com", "6900000000", " "));
    }

    @Test
    void createRejectsAnEmailThatIsAlreadyRegistered() {
        when(guests.findByEmailIgnoreCase("maria@example.com"))
                .thenReturn(Optional.of(new Guest("Other", "Person", "maria@example.com", null, "Greece", null)));

        assertCreateFails("Email already registered", valid());
    }

    @Test
    void createReportsAllProblemsInOrder() {
        assertCreateFails(
                "First name must contain at least 2 characters; Last name must contain at least 2 characters; "
                        + "Valid email is required; Invalid phone; Country is required",
                details("M", "", "bad", "x", null));
    }

    @Test
    void duplicateEmailErrorSitsBetweenEmailAndPhoneErrors() {
        when(guests.findByEmailIgnoreCase("maria@example.com"))
                .thenReturn(Optional.of(new Guest("Other", "Person", "maria@example.com", null, "Greece", null)));

        assertCreateFails("Email already registered; Invalid phone",
                details("Maria", "Doe", "maria@example.com", "x", "Greece"));
    }

    @Test
    void invalidCreateSavesAndRecordsNothing() {
        assertThrows(IllegalArgumentException.class,
                () -> service.createGuest(details("M", "Doe", "maria@example.com", null, "Greece"), "test", true));

        verify(guests, never()).save(any());
        verify(events, never()).save(any());
        assertTrue(audit.queuedEmails().isEmpty());
    }

    // ---- updateGuest ----

    @Test
    void updateChangesEveryFieldAndNotifiesTheGuest() {
        Guest target = existingGuest(1L, "old@example.com");
        GuestDetails d = new GuestDetails("  Maria ", "Doe", "New@Example.com", "6900000000", "Greece", "AB123",
                true);

        Guest g = service.updateGuest(1L, d, "test", true);

        assertSame(target, g);
        assertEquals("Maria", g.getFirstName());
        assertEquals("Doe", g.getLastName());
        assertEquals("new@example.com", g.getEmail());
        assertEquals("6900000000", g.getPhone());
        assertEquals("Greece", g.getCountry());
        assertEquals("AB123", g.getDocumentNumber());
        assertTrue(g.isVip());
        verify(guests).save(target);
        verify(events).save(any(HotelEvent.class));
        assertEquals(1, audit.queuedEmails().size());
        assertTrue(audit.queuedEmails().get(0).contains("TO=new@example.com|SUBJECT=Profile updated"));
    }

    @Test
    void updateWithoutNoticeQueuesNoEmail() {
        existingGuest(1L, "old@example.com");

        service.updateGuest(1L, valid(), "test", false);

        assertTrue(audit.queuedEmails().isEmpty());
    }

    @Test
    void updateMayKeepTheGuestsOwnEmail() {
        Guest target = existingGuest(1L, "old@example.com");
        when(guests.findByEmailIgnoreCase("old@example.com")).thenReturn(Optional.of(target));

        assertDoesNotThrow(() -> service.updateGuest(1L,
                details("Maria", "Doe", "old@example.com", "6900000000", "Greece"), "test", false));
    }

    @Test
    void updateRejectsAnEmailBelongingToAnotherGuest() {
        existingGuest(1L, "old@example.com");
        Guest other = existingGuest(2L, "taken@example.com");
        when(guests.findByEmailIgnoreCase("taken@example.com")).thenReturn(Optional.of(other));

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> service.updateGuest(1L,
                details("Maria", "Doe", "taken@example.com", "6900000000", "Greece"), "test", false));

        assertEquals("Email already registered", e.getMessage());
        verify(guests, never()).save(any());
    }

    @Test
    void updateOfUnknownGuestFailsBeforeValidation() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service.updateGuest(99L, details("M", "", "bad", "x", null), "test", false));

        assertEquals("Guest not found", e.getMessage());
    }

    // ---- recordCompletedStay ----

    @Test
    void completedStayCountsTheStayAndAwardsOnePointPerFullTenEuro() {
        Guest g = new Guest("Maria", "Doe", "maria@example.com", null, "Greece", null);

        service.recordCompletedStay(g, new BigDecimal("215"));

        assertEquals(1, g.getStays());
        assertEquals(21, g.getLoyaltyPoints());
    }

    @Test
    void exactlyTenEuroEarnsOnePoint() {
        Guest g = new Guest("Maria", "Doe", "maria@example.com", null, "Greece", null);

        service.recordCompletedStay(g, new BigDecimal("10"));

        assertEquals(1, g.getLoyaltyPoints());
    }

    @Test
    void lessThanTenEuroEarnsNoPointsButStillCountsTheStay() {
        Guest g = new Guest("Maria", "Doe", "maria@example.com", null, "Greece", null);

        service.recordCompletedStay(g, new BigDecimal("9.99"));

        assertEquals(1, g.getStays());
        assertEquals(0, g.getLoyaltyPoints());
    }

    @Test
    void fractionsOfTenEuroAreRoundedDown() {
        Guest g = new Guest("Maria", "Doe", "maria@example.com", null, "Greece", null);

        service.recordCompletedStay(g, new BigDecimal("19.99"));

        assertEquals(1, g.getLoyaltyPoints());
    }

    @Test
    void completedStayAddsToExistingStaysAndPoints() {
        Guest g = new Guest("Maria", "Doe", "maria@example.com", null, "Greece", null);
        g.setStays(3);
        g.setLoyaltyPoints(50);

        service.recordCompletedStay(g, new BigDecimal("200"));

        assertEquals(4, g.getStays());
        assertEquals(70, g.getLoyaltyPoints());
    }

    // ---- getGuest ----

    @Test
    void getGuestOfUnknownIdFails() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> service.getGuest(99L));
        assertEquals("Guest not found", e.getMessage());
    }

    // ---- helpers ----

    private GuestDetails valid() {
        return details("Maria", "Doe", "maria@example.com", "6900000000", "Greece");
    }

    private GuestDetails details(String first, String last, String email, String phone, String country) {
        return new GuestDetails(first, last, email, phone, country, null, false);
    }

    private void assertCreateFails(String expectedMessage, GuestDetails d) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service.createGuest(d, "test", false));
        assertEquals(expectedMessage, e.getMessage());
    }

    private Guest existingGuest(Long id, String email) {
        Guest g = spy(new Guest("Old", "Name", email, "6911111111", "Italy", "D1"));
        doReturn(id).when(g).getId();
        when(guests.findById(id)).thenReturn(Optional.of(g));
        return g;
    }

}