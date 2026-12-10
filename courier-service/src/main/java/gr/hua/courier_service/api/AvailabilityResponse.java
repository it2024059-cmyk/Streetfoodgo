package gr.hua.courier_service.api;

//Απαντηση αν ο οδηγος ειναι διαθεσιμος(διαθεσιμοτητα, χρονος παραδοσης, κοστος)
public record AvailabilityResponse(boolean available, int minutes, double cost) {
}
