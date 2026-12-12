package gr.hua.streetfoodgo.courier;

//Περιεχει το idoempotency key και το αιτημα παραδοσης
public record DeliveryInfo(String deliveryId, String orderId, String status) {
}
