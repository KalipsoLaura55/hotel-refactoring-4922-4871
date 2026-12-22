package gr.uoi.cse.hotel.service;

public record CheckInDetails(int adults, int children, String documentNumber, boolean roomInspected, String notes) {

    public int guestCount() {
        return adults + children;
    }

}