package gr.hua.streetfoodgo.courier;

import jakarta.validation.constraints.NotBlank;

//Στοιχεια αιτηματος προς τον courier
public record CreateDeliveryRequest(@NotBlank String orderId, @NotBlank String pickup, @NotBlank String dropoff) {

}
