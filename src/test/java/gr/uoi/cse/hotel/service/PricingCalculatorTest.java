package gr.uoi.cse.hotel.service;

import gr.uoi.cse.hotel.model.Room;
import gr.uoi.cse.hotel.model.RoomType;
import gr.uoi.cse.hotel.service.PricingCalculator.PriceBreakdown;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

class PricingCalculatorTest {

    PricingCalculator calculator = new PricingCalculator();
    Room room = new Room("102", RoomType.DOUBLE, 2, new BigDecimal("100"));

    // ---- room rates ----

    @Test
    void ordinaryWeekNightsCostTheBasePrice() {
        PriceBreakdown p = price(stay(date(2027, 2, 1), date(2027, 2, 3)), false);

        assertAmount("200.00", p.roomAmount());
        assertAmount("0", p.extras());
        assertAmount("0.00", p.discount());
        assertAmount("200.00", p.total());
    }

    @Test
    void fridayAndSaturdayNightsCostFifteenPercentMore() {
        assertAmount("115.00", price(stay(date(2027, 2, 5), date(2027, 2, 6)), false).total());
        assertAmount("115.00", price(stay(date(2027, 2, 6), date(2027, 2, 7)), false).total());
        assertAmount("230.00", price(stay(date(2027, 2, 5), date(2027, 2, 7)), false).total());
    }

    @Test
    void sundayNightHasNoWeekendSurcharge() {
        assertAmount("100.00", price(stay(date(2027, 2, 7), date(2027, 2, 8)), false).total());
    }

    @Test
    void julyAndAugustCostFortyPercentMore() {
        assertAmount("280.00", price(stay(date(2027, 7, 5), date(2027, 7, 7)), false).total());
        assertAmount("140.00", price(stay(date(2027, 8, 2), date(2027, 8, 3)), false).total());
    }

    @Test
    void juneAndSeptemberCostTwentyPercentMore() {
        assertAmount("240.00", price(stay(date(2027, 6, 1), date(2027, 6, 3)), false).total());
        assertAmount("120.00", price(stay(date(2027, 9, 1), date(2027, 9, 2)), false).total());
    }

    @Test
    void seasonAndWeekendSurchargesCombine() {
        // Friday 2 July: 100 x 1.40 x 1.15
        assertAmount("161.00", price(stay(date(2027, 7, 2), date(2027, 7, 3)), false).total());
    }

    // ---- extras ----

    @Test
    void breakfastCostsTwelvePerGuestPerNight() {
        StayDetails stay = stay(date(2027, 2, 1), date(2027, 2, 3), 2, 1, true, false, false, null);

        PriceBreakdown p = price(stay, false);

        assertAmount("72", p.extras());
        assertAmount("272.00", p.total());
    }

    @Test
    void parkingCostsEightPerNight() {
        PriceBreakdown p = price(stay(date(2027, 2, 1), date(2027, 2, 3), 1, 0, false, true, false, null), false);

        assertAmount("16", p.extras());
        assertAmount("216.00", p.total());
    }

    @Test
    void airportTransferIsAFlatFortyFiveRegardlessOfNights() {
        assertAmount("245.00",
                price(stay(date(2027, 2, 1), date(2027, 2, 3), 1, 0, false, false, true, null), false).total());
        assertAmount("345.00",
                price(stay(date(2027, 2, 1), date(2027, 2, 4), 1, 0, false, false, true, null), false).total());
    }

    // ---- discounts ----

    @Test
    void vipDiscountIsTenPercentOfRoomAndExtras() {
        PriceBreakdown p = price(stay(date(2027, 2, 1), date(2027, 2, 3), 1, 0, true, false, false, null), true);

        assertAmount("22.40", p.discount());
        assertAmount("201.60", p.total());
    }

    @Test
    void summerPromoIsTenPercentOfTheRoomOnlyAndIgnoresCase() {
        StayDetails withParking = stay(date(2027, 2, 1), date(2027, 2, 3), 1, 0, false, true, false, "summer10");

        PriceBreakdown p = price(withParking, false);

        assertAmount("20.00", p.discount());
        assertAmount("196.00", p.total());
    }

    @Test
    void unknownPromoCodeGivesNoDiscount() {
        PriceBreakdown p = price(stay(date(2027, 2, 1), date(2027, 2, 3), 1, 0, false, false, false, "WINTER5"),
                false);

        assertAmount("0.00", p.discount());
    }

    @Test
    void sevenNightsEarnsSevenPercentOffTheRoom() {
        // Mon 1 Feb - Mon 8 Feb: 5 ordinary nights + Fri + Sat = 500 + 230
        PriceBreakdown p = price(stay(date(2027, 2, 1), date(2027, 2, 8)), false);

        assertAmount("730.00", p.roomAmount());
        assertAmount("51.10", p.discount());
        assertAmount("678.90", p.total());
    }

    @Test
    void sixNightsEarnsNoLongStayDiscount() {
        PriceBreakdown p = price(stay(date(2027, 2, 1), date(2027, 2, 7)), false);

        assertAmount("630.00", p.total());
        assertAmount("0.00", p.discount());
    }

    @Test
    void discountsStack() {
        StayDetails stay = stay(date(2027, 2, 1), date(2027, 2, 8), 1, 0, false, false, false, "SUMMER10");

        PriceBreakdown p = price(stay, true);

        // VIP 73.00 + promo 73.00 + long stay 51.10
        assertAmount("197.10", p.discount());
        assertAmount("532.90", p.total());
    }

    // ---- StayDetails.nights ----

    @Test
    void nightsCountsTheDaysBetweenCheckInAndCheckOut() {
        assertEquals(1, stay(date(2027, 2, 1), date(2027, 2, 2)).nights());
        assertEquals(7, stay(date(2027, 2, 1), date(2027, 2, 8)).nights());
        assertEquals(3, stay(date(2027, 2, 27), date(2027, 3, 2)).nights());
    }

    // ---- helpers ----

    private PriceBreakdown price(StayDetails stay, boolean vip) {
        return calculator.calculatePrice(room, stay, vip);
    }

    private StayDetails stay(LocalDate checkIn, LocalDate checkOut) {
        return stay(checkIn, checkOut, 1, 0, false, false, false, null);
    }

    private StayDetails stay(LocalDate checkIn, LocalDate checkOut, int adults, int children, boolean breakfast,
                             boolean parking, boolean transfer, String promoCode) {
        return new StayDetails(1L, checkIn, checkOut, adults, children, breakfast, parking, transfer, null, "DIRECT",
                promoCode);
    }

    private static LocalDate date(int year, int month, int day) {
        return LocalDate.of(year, month, day);
    }

    private static void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

}