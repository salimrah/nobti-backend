package ma.nobti.queue.domain.model;

import java.util.List;

public enum QueueMemberStatus {
    WAITING,
    NOTIFIED,
    ACTIVE,
    COMPLETED,
    CANCELLED;

    /** Still in the line: waiting or being served. */
    public static final List<QueueMemberStatus> UNFINISHED = List.of(WAITING, NOTIFIED, ACTIVE);
}
