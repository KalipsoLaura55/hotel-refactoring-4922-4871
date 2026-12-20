package gr.uoi.cse.hotel.service;

import java.util.List;

public class Validation {

    private Validation(){}

    static void failIfAny(List<String> errors){
        if (!errors.isEmpty())
            throw new IllegalArgumentException(String.join("; ", errors));
    }
}
