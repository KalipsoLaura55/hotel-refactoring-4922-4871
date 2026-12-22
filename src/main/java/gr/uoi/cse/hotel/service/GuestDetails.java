package gr.uoi.cse.hotel.service;

public record GuestDetails(String firstName, String lastName, String email, String phone, String country,
                           String documentNumber, boolean vip) {

}