package gr.hua.courier_service.api;

import jakarta.annotation.PostConstruct;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.beans.factory.annotation.Value;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Map;

@RestController
@RequestMapping(value = "/api", produces = MediaType.APPLICATION_JSON_VALUE)
public class CourierController {

    //Καταει ολα τα Delivery με κλεδι το id τους
    private final ConcurrentHashMap<String, Delivery> orders;
    //Πινακασ μνημης που κραταει ποια Idempotency-Key εχουν χρησιμοποιηθει και τι αιτηματα τους αντιστοιχουν
    private final ConcurrentHashMap<String, Record> records;
    //Μετρητης που αυξανεται με καθε νεα αποστολη που δημιουργειται
    private final AtomicInteger atInt;

    @Value("${courier.api-token}")
    private String token;

    //κατασταση βλαβων None η Delay η Error
    private volatile String status = "None";
    private volatile long delay = 0;

    //Συνδεει το request με υο delivery που δημιουργηθηκε
    private record Record(DeliveryRequest req, Delivery delivery){
    }

    public CourierController() {
        this.orders = new ConcurrentHashMap<>();
        this.records = new ConcurrentHashMap<>();
        this.atInt = new AtomicInteger(1);
    }

    //Επιστρεφει αν ενας οδηγος ειναι διαθεσιμος
    @GetMapping("/drivers/availability")
    public AvailabilityResponse availability(@RequestParam String area) {
        errorSim();
        delaySim();
        if (area.equalsIgnoreCase("none") || area.isBlank()) {
            return new AvailabilityResponse(false, 0, 0.0);
        }
        return new AvailabilityResponse(true, 35, 2.0);
    }

    //Επιστρεφει μια συγκεκριμενη αποστολη συμφωνα με το id τησ
    @GetMapping("/deliveries/{id}")
    public Delivery getDelivery(@PathVariable String id) {
        final Delivery delivery = this.orders.get(id);
        if (delivery == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "delivery was not found");
        }
        return delivery;
    }

    //Δημιουργει μια καινουργια αναθεση
    @PostMapping("/deliveries")
    public ResponseEntity<Delivery> createDel(@RequestHeader(value = "Authorization", required = false) String tokenHeader, @RequestHeader("Idempotency-Key") String idKey,@Valid @RequestBody DeliveryRequest request) {

        //Ελεγχος αιτηματων χωρις η με λαθος token
        if(tokenHeader == null || !tokenHeader.equals("Bearer " + this.token)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "empty or invalid token");
        }

        errorSim();

        //Αν το idempotencyKey υπαρχει ηδη, επιστρεφει ξανα την αποθηκευμενη εγγραφη
        final Record r = this.records.computeIfAbsent(idKey, key -> {
            final String id = "Delivery-" + this.atInt.incrementAndGet();
            final Delivery del = new Delivery(id, request.orderId(), "Assigned");
            this.orders.put(id, del);
            return new Record(request, del);
        });

        //Αν το ιδιο idempotencyKey χρησιμοποιηθει με διαφορετικα στοιχεια αιτηματος, επιστρεφει conflict
        if(!r.req().equals(request)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This Idempotency-Key has already been used for another delivery");
        }
        delaySim();
        return ResponseEntity.status(HttpStatus.CREATED).body(r.delivery());
    }

    //Αρχικοποιηση Δεδομενων
    @PostConstruct
    private void populateInitialData(){
        this.orders.put("Delivery-56", new Delivery("Delivery-56", "Order-1", "Assigned"));

    }

    //Αν η προσομοιωση ειναι Error, η απαντηση ειναι 503
    private void errorSim() {
        if("Error".equals(this.status)){
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "courier is not available right now");
        }
    }

    //Αν η προσομοιωση ειναι Delay κανει την απαντηση αργη
    private void delaySim() {
        if("Delay".equals(this.status) && delay > 0) {
            try {
                Thread.sleep(delay);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    //Αλλαγη κατασταση προσομοιωσης
    @PostMapping("/admin/simulate")
    public Map<String, Object> simulate (@RequestParam String status, @RequestParam(defaultValue = "0")long delay) {
        if(!status.equals("Error") && !status.equals("Delay") && !status.equals("None")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, " status should be Error or Delay or None");
        }
        this.status = status;
        this.delay = delay;
        return Map.of("Status", this.status, "Delay", this.delay);
    }



}
