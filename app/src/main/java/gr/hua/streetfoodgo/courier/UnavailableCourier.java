package gr.hua.streetfoodgo.courier;

//Κλαση για οταν ο courier δεν απαντα η υπαρχει καποιο προβλημα
public class UnavailableCourier extends RuntimeException{
    public UnavailableCourier(String message, Throwable problem) {
        super(message,problem);
    }
}
