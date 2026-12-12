package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.Room;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;

@Component
public class PricingCalculator {

    public record PriceBreakdown(BigDecimal roomAmount, BigDecimal extras,
                                 BigDecimal discount, BigDecimal total) {
    }

    public PriceBreakdown calculatePrice(Room room, LocalDate checkIn, LocalDate checkOut, int guestCount,
                                         boolean breakfast, boolean parking, boolean transfer,
                                         String promoCode, boolean vip){
        long nights = Duration.between(checkIn.atStartOfDay(), checkOut.atStartOfDay()).toDays();
        BigDecimal roomAmount = calculateRoomAmount(room.getBasePrice(), checkIn, nights);
        BigDecimal extras = calculateExtras(guestCount, nights, breakfast, parking, transfer);
        BigDecimal subtotal = roomAmount.add(extras);
        BigDecimal discount = calculateDiscount(subtotal, roomAmount, nights, promoCode, vip);
        BigDecimal total = subtotal.subtract(discount).setScale(2, RoundingMode.HALF_UP);

        return new PriceBreakdown(roomAmount.setScale(2, RoundingMode.HALF_UP), extras,
                discount.setScale(2, RoundingMode.HALF_UP), total);
    }

    public BigDecimal calculateRoomAmount(BigDecimal basePrice, LocalDate checkIn, long nights) {
        BigDecimal amount = BigDecimal.ZERO;
        for (int i = 0; i < nights; i++) {
            amount = amount.add(nightlyRate(basePrice, checkIn.plusDays(i)));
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

    private BigDecimal calculateExtras(int guestCount, long nights, boolean breakfast, boolean parking,
                                       boolean transfer) {
        BigDecimal extras = BigDecimal.ZERO;
        if (breakfast)
            extras = extras.add(new BigDecimal(12 * guestCount * nights));
        if (parking)
            extras = extras.add(new BigDecimal(8 * nights));
        if (transfer)
            extras = extras.add(new BigDecimal("45"));
        return extras;

    }

    private BigDecimal calculateDiscount(BigDecimal subtotal, BigDecimal roomAmount, long nights, String promoCode,
                                         boolean vip) {
        BigDecimal discount = BigDecimal.ZERO;
        if (vip)
            discount = discount.add(subtotal.multiply(new BigDecimal("0.10")));
        if ("SUMMER10".equalsIgnoreCase(promoCode))
            discount = discount.add(roomAmount.multiply(new BigDecimal("0.10")));
        if (nights >= 7)
            discount = discount.add(roomAmount.multiply(new BigDecimal("0.07")));
        return discount;

    }
}
