package gr.hua.streetfoodgo.courier;

//Ελεγχος διαθεσιμτητας οδηγου
public record Availability(boolean available, int minutes, double cost) {
}
