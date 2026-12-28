package ma.nobti.shared.domain.exception;

/** Push notifications are switched off, so retrying is pointless. */
public class PushDisabledException extends PushDeliveryException {

    public PushDisabledException() {
        super(false, "Push notifications are disabled", null);
    }
}
