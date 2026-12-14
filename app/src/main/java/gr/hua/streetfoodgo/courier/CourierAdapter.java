package gr.hua.streetfoodgo.courier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.io.IOException;
import java.time.Duration;
import java.util.function.Supplier;

@Component
public class CourierAdapter implements CourierGateway {

    private final RestClient client;
    private final String token;
    private static final Logger logger = LoggerFactory.getLogger(CourierAdapter.class);

    //Μεγιστος αριθμος προσπαθειων
    private final int maxAttempts;
    //Χρονος αναμονης μετα απο καθε προσπαθεια, μεγαλωνει με καθε προσπαθεια
    private final long backoffMs;

    //Αρχικοποιηση Http client για να επικοινωνει με courier με timeouts και token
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

        //Δημιουργια RestClient με το url και τα timeouts
        this.client = RestClient.builder()
                .baseUrl(url).requestFactory(requestFactory).build();
        this.token = apiToken;

        this.maxAttempts = maxAttempts;
        this.backoffMs = backoffMs;
    }

    @Override
    //Ψαχνει αν υπαρχει διαθεσιμος οδηγος στην περιοχη
    public Availability areaAvailability(String area) {
        return withRetry("Get availability", () ->
                this.client.get()
                        .uri("/api/drivers/availability?area={area}", area)
                        .retrieve()
                        .body(Availability.class));
    }

    @Override
    //Ζητα να αναθεσει παραδοση
    //Με το idKey αποτρεπουμε την δημιουργια δευτερης παραδοσης οταν γινεται επαναληψη
    public DeliveryInfo requestDelivery(String idKey, CreateDeliveryRequest info) {
        return withRetry("Post delivery", () ->
                this.client.post()
                        .uri("/api/deliveries")
                        .header("Authorization", "Bearer " + this.token)
                        .header("Idempotency-Key", idKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(info)
                        .retrieve()
                        .body(DeliveryInfo.class));
    }

    //Εκτελει την κληση και, αν αποτυχει με προσωρινο προβλημα, την ξαναδοκιμαζει
    private <T> T withRetry(String action, Supplier<T> call) {

        //Κραταει το τελευταιο σφαλμα
        RuntimeException lastError = null;

        for (int attempt = 1; attempt <= this.maxAttempts; attempt++) {
            try {
                //Αν πετυχει, επιστρεφει αμεσως το αποτελεσμα
                return call.get();

            } catch (RestClientException e) {
                //Σφαλματα που δεν αξιζει να ξαναδοκιμαστουν (π.χ. 4xx) πεταγονται αμεσως
                if (!isTransient(e)) {
                    throw e;
                }
                lastError = e;
                logger.warn("{}: attempt {} from {} failed: {}", action, attempt, this.maxAttempts, e.getMessage());

                //Περιμενει πριν την επομενη προσπαθεια (οχι μετα την τελευταια)
                if (attempt < this.maxAttempts) {
                    try {
                        Thread.sleep(this.backoffMs * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
        }
        //Αν εξαντληθηκαν ολες οι προσπαθειες
        throw new UnavailableCourier("Courier is unavailable right now after " + this.maxAttempts + " attempts", lastError);
    }

    //Προσωρινο προβλημα: 5xx ή προβλημα δικτυου (timeout, αποτυχια συνδεσης). Τα 4xx οχι,
    //γιατι το ιδιο αιτημα θα αποτυχει ξανα.
    private boolean isTransient(RestClientException e) {
        if (e instanceof HttpServerErrorException) {
            return true;
        }
        if (e instanceof RestClientResponseException) {
            return false;
        }
        return e instanceof ResourceAccessException || e.getCause() instanceof IOException;
    }
}
