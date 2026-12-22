package gr.uoi.cse.hotel.service;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class ExtraChargesTest {

    private static final BigDecimal TEN = new BigDecimal("10");

    @Test
    void totalIsTheSumOfAllThreeCharges() {
        ExtraCharges charges = new ExtraCharges(new BigDecimal("10"), new BigDecimal("5.50"), new BigDecimal("2"));

        assertEquals(0, charges.total().compareTo(new BigDecimal("17.50")));
    }

    @Test
    void zeroAndPositiveChargesAreValid() {
        assertTrue(new ExtraCharges(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO).areValid());
        assertTrue(new ExtraCharges(TEN, TEN, TEN).areValid());
    }

    @Test
    void anyNegativeChargeIsInvalid() {
        BigDecimal negative = new BigDecimal("-0.01");
        assertFalse(new ExtraCharges(negative, TEN, TEN).areValid());
        assertFalse(new ExtraCharges(TEN, negative, TEN).areValid());
        assertFalse(new ExtraCharges(TEN, TEN, negative).areValid());
    }

    @Test
    void anyMissingChargeIsInvalid() {
        assertFalse(new ExtraCharges(null, TEN, TEN).areValid());
        assertFalse(new ExtraCharges(TEN, null, TEN).areValid());
        assertFalse(new ExtraCharges(TEN, TEN, null).areValid());
    }

}