package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.*;
import gr.uoi.cse.hotel.repository.*;
import org.junit.jupiter.api.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;


public class PaymentServiceTest {

    ReservationRepository reservations = mock(ReservationRepository.class);
    PaymentRepository payments = mock(PaymentRepository.class);
    EventRepository events = mock(EventRepository.class);

    AuditLog audit;
    PaymentService paymentService;

    Room room;
    Guest guest;

    @BeforeEach
    void setup(){
        audit = new AuditLog(events);
        paymentService = new PaymentService(payments, reservations, audit);

        room = new Room("102", RoomType.DOUBLE, 2, new BigDecimal("100"));
        guest = new Guest("Maria", "Doe", "maria@example.com", "6900000000", "Greece", "AA123");

        when(payments.save(any())).thenAnswer(x -> x.getArgument(0));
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

    // ----- helper -----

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
