package gr.hua.courier_service.api;

import jakarta.validation.constraints.NotBlank;

//Στοιχεια αιτηματος που στελνει η εφαρμογη για την δημιουργια της παραδοσης
public record DeliveryRequest(@NotBlank String orderId, @NotBlank String pickup, @NotBlank String dropoff) {
}
