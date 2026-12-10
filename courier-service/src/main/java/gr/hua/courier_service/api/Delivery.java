package gr.hua.courier_service.api;

//Μια αναθεση παραδοσης που αποθηκευει η υπηρεσια
public record Delivery(String deliveryId, String orderId, String status) {
}
