package gr.hua.streetfoodgo.courier;

import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.MediaType;

import java.time.Duration;
@Component

public class CourierAdapter implements CourierGateway {

    private final RestClient client;
    private final String token;

    //Αρχικοποιηση Http client για να επικοινωνει με courier με timouts και token
    public CourierAdapter(
        @Value("${courier.base-url}") String url,
        @Value("${courier.api-token}") String apiToken,
        @Value("${courier.connect-timeout-ms}") long connectTimeout,
        @Value("${courier.read-timeout-ms}") long readTimeout
        ){

        final SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();

        //Ορισμος μεγιστου χρονου αναμονης για συνδεση με courier
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeout));

        //Ορισμος μεγιστου χρονου αναμονης απαντησης
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeout));

        //Δημιουργεια RestClient με το url και τα timeouts
        this.client = RestClient.builder()
                .baseUrl(url).requestFactory(requestFactory).build();
        this.token = apiToken;
    }

    @Override
    //Ψαχνει αν υπαρχει διαθεσιμος οδηγος στην περιοχη
    public Availability areaAvailability(String area) {
        try {
            return this.client.get()
                    .uri("/api/drivers/availability?area={area}", area)
                    .retrieve()
                    .body(Availability.class);
        } catch (ResourceAccessException | HttpServerErrorException e) {

            //Ο courier δεν ειναι διαθεσιμος
            throw new UnavailableCourier("courier is currently unavailable", e);
        }
    }


    @Override
    //Ζητα να αναθεσει παραδοση
    //Με το idKey αποτρεπουμε την δημιουργια δευτερης παραδοσης οταν γινεται επαναληψη
    public DeliveryInfo requestDelivery(String idKey, CourierGateway info) {
        try {
            return this.client.post()
                    .uri("/api/deliveries")
                    .header("Authorization", "Bearer " + this.token)
                    .header("Idempotency-Key", idKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(info)
                    .retrieve()
                    .body(DeliveryInfo.class);
        } catch (ResourceAccessException | HttpServerErrorException e) {
            throw new UnavailableCourier("courier is currently unavailable", e);
        }
    }

}
