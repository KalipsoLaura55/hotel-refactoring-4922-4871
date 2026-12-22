package gr.uoi.cse.hotel.service;

import java.math.BigDecimal;

public record ExtraCharges(BigDecimal minibar, BigDecimal damages, BigDecimal lateFee) {

    public boolean areValid() {
        return isNonNegative(minibar) && isNonNegative(damages) && isNonNegative(lateFee);
    }

    public BigDecimal total() {
        return minibar.add(damages).add(lateFee);
    }

    private static boolean isNonNegative(BigDecimal amount) {
        return amount != null && amount.signum() >= 0;
    }

}