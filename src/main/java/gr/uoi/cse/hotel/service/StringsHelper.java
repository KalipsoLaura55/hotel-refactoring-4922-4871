package gr.uoi.cse.hotel.service;

public class StringsHelper {

    private StringsHelper(){}

    static String clean(String s){
        return s == null || s.isBlank() ? null : s.trim();
    }
}
