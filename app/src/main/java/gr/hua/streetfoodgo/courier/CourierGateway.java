package gr.hua.streetfoodgo.courier;

//Port επικοικωνικας μεταξυ εφαρμογης και υπηρεσιας courier
public interface CourierGateway {

    //Ελεγχος διαθεσιμοτητας οδηγων σε συγκεκριμενη περιοχη
    Availability areaAvailability(String area);

    //Αιτημα για αναθεση παραδοσης
    DeliveryInfo requestDelivery(String idKey, CreateDeliveryRequest info);
}
