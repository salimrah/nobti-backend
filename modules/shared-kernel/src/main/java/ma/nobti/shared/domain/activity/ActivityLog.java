package ma.nobti.shared.domain.activity;

/** Records what happened, for statistics and training. Never texts, names, phone numbers or exact positions. */
public interface ActivityLog {

    /** Belongs to the caller's transaction: the event is recorded if, and only if, the change happens. */
    void record(ActivityEvent event);

    /**
     * For what did not happen, such as a refused request, and for requests that only read. It is saved outside of
     * the caller's transaction, and may be lost when the server stops at that moment.
     */
    void recordAnyway(ActivityEvent event);
}
