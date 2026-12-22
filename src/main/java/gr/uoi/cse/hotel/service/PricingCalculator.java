package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.Room;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;

@Component
public class PricingCalculator {

    public record PriceBreakdown(BigDecimal roomAmount, BigDecimal extras, BigDecimal discount, BigDecimal total) {
    }

    public PriceBreakdown calculatePrice(Room room, StayDetails stay, boolean vip) {

        BigDecimal roomAmount = calculateRoomAmount(room.getBasePrice(), stay);
        BigDecimal extras = calculateExtras(stay);
        BigDecimal subtotal = roomAmount.add(extras);
        BigDecimal discount = calculateDiscount(stay, vip, roomAmount, subtotal);
        BigDecimal total = subtotal.subtract(discount).setScale(2, RoundingMode.HALF_UP);

        return new PriceBreakdown(roomAmount.setScale(2, RoundingMode.HALF_UP), extras,
                discount.setScale(2, RoundingMode.HALF_UP), total);

    }

    private BigDecimal calculateRoomAmount(BigDecimal basePrice, StayDetails stay) {
        BigDecimal amount = BigDecimal.ZERO;
        for (int i = 0; i < stay.nights(); i++) {
            amount = amount.add(nightlyRate(basePrice, stay.checkIn().plusDays(i)));
        }
        return amount;

    }

    private BigDecimal nightlyRate(BigDecimal basePrice, LocalDate day) {
        BigDecimal rate = basePrice;
        int month = day.getMonthValue();
        if (month == 7 || month == 8)
            rate = rate.multiply(new BigDecimal("1.40"));
        else if (month == 6 || month == 9)
            rate = rate.multiply(new BigDecimal("1.20"));
        if (day.getDayOfWeek() == DayOfWeek.FRIDAY || day.getDayOfWeek() == DayOfWeek.SATURDAY)
            rate = rate.multiply(new BigDecimal("1.15"));
        return rate;

    }

    private BigDecimal calculateExtras(StayDetails stay) {
        BigDecimal extras = BigDecimal.ZERO;
        if (stay.breakfast())
            extras = extras.add(new BigDecimal(12 * stay.guestCount() * stay.nights()));
        if (stay.parking())
            extras = extras.add(new BigDecimal(8 * stay.nights()));
        if (stay.airportTransfer())
            extras = extras.add(new BigDecimal("45"));
        return extras;

    }

    private BigDecimal calculateDiscount(StayDetails stay, boolean vip, BigDecimal roomAmount, BigDecimal subtotal) {
        BigDecimal discount = BigDecimal.ZERO;
        if (vip)
            discount = discount.add(subtotal.multiply(new BigDecimal("0.10")));
        if ("SUMMER10".equalsIgnoreCase(stay.promoCode()))
            discount = discount.add(roomAmount.multiply(new BigDecimal("0.10")));
        if (stay.nights() >= 7)
            discount = discount.add(roomAmount.multiply(new BigDecimal("0.07")));
        return discount;

    }

}