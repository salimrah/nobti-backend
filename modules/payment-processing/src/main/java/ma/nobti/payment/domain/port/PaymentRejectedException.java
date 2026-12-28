package ma.nobti.payment.domain.port;

/** The payment provider refused the operation, so it is certain that no money moved. */
public class PaymentRejectedException extends IllegalStateException {

    public PaymentRejectedException(String message) {
        super(message);
    }

    public PaymentRejectedException(String message, Throwable cause) {
        super(message, cause);
    }
}
