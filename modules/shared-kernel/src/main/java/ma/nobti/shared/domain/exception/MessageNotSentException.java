package ma.nobti.shared.domain.exception;

/** A text message or email that the user is waiting for could not be handed to the provider. */
public class MessageNotSentException extends RuntimeException {

    public MessageNotSentException(Throwable cause) {
        super("The message could not be sent. Please try again later.", cause);
    }
}
