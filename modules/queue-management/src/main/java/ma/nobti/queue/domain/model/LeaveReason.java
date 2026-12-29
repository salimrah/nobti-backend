package ma.nobti.queue.domain.model;

/** Why a visit ended before it was completed. */
public enum LeaveReason {
    /** The client left. */
    LEFT,
    /** The business said that the client did not come. */
    NO_SHOW,
    /** Nobody called or checked out the client, so the nightly job ended the visit. */
    ABANDONED,
    /** The business had closed its queue with the client still in it. */
    CLOSED,
    ACCOUNT_DELETED
}
