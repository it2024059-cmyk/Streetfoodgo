package gr.hua.streetfoodgo.courier;

import org.slf4j.LoggerFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.MediaType;
import org.slf4j.Logger;
import java.util.function.Supplier;
import org.slf4j.LoggerFactory;

import java.time.Duration;


@Component

public class CourierAdapter implements CourierGateway {

    private final RestClient client;
    private final String token;
    private static final Logger logger = LoggerFactory.getLogger(CourierAdapter.class);

    //Μεγιστος αριθμος προσπαθειων
    private final int maxAttempts;
    //Χρονος αναμονης μετα απο καθε προσοαθεια, μεγαλωνει με καθε προσπαθεια
    private final long backoffMs;

    //Αρχικοποιηση Http client για να επικοινωνει με courier με timouts και token
    public CourierAdapter(
        @Value("${courier.base-url}") String url,
        @Value("${courier.api-token}") String apiToken,
        @Value("${courier.connect-timeout-ms}") long connectTimeout,
        @Value("${courier.read-timeout-ms}") long readTimeout,
        @Value("${courier.max-attempts}") int maxAttempts,
        @Value("${courier.retry-backoff}") long backoffMs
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

        this.maxAttempts = maxAttempts;
        this.backoffMs = backoffMs;
    }

    @Override
    //Ψαχνει αν υπαρχει διαθεσιμος οδηγος στην περιοχη
    public Availability areaAvailability(String area) {
        try {
            return withRetry("Get availability", () ->
                    this.client.get()
                    .uri("/api/drivers/availability?area={area}", area)
                    .retrieve()
                    .body(Availability.class));
        } catch (ResourceAccessException | HttpServerErrorException e) {

            //Ο courier δεν ειναι διαθεσιμος
            throw new UnavailableCourier("courier is currently unavailable", e);
        }
    }
    @Override
    //Ζητα να αναθεσει παραδοση
    //Με το idKey αποτρεπουμε την δημιουργια δευτερης παραδοσης οταν γινεται επαναληψη
    public DeliveryInfo requestDelivery(String idKey, CreateDeliveryRequest info) {
        try {
            return withRetry("Post delivery", () ->
                    this.client.post()
                    .uri("/api/deliveries")
                    .header("Authorization", "Bearer " + this.token)
                    .header("Idempotency-Key", idKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(info)
                    .retrieve()
                    .body(DeliveryInfo.class));
        } catch (ResourceAccessException | HttpServerErrorException e) {
            throw new UnavailableCourier("courier is currently unavailable", e);
        }
    }

    private <T> T withRetry(String action, Supplier<T> call) {

        //Καραταει το τελευταιο Error
        RuntimeException lastError = null;

        for(int attempt = 1; attempt <= this.maxAttempts; attempt++) {
            //Αν πετυχει επιστρεφει αμεσως την μεθοδο
            try{
                return call.get();

            //Αν αποτυχει με σφαλμα δικτυου η timeout η σφαλμα 5χχ την ξανα δοκιμαζει
            } catch (ResourceAccessException | HttpServerErrorException e) {
                lastError = e;
                logger.warn("{}: attempt {} from {} failed: {}", action, attempt, this.maxAttempts, e.getMessage());

                //Περιμενει πριν την επομενη προσπαθεια
                if (attempt < this.maxAttempts) {
                    try {
                        Thread.sleep(this.backoffMs * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        }
        //Αν ο βροχος τελειωσει με επιτυχια
        throw new UnavailableCourier("Courier is unavailable right now after " + this.maxAttempts + " attempts", lastError);

    }

}
