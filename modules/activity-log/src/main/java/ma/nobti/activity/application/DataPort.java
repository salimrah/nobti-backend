package ma.nobti.activity.application;

import java.util.UUID;

public interface DataPort {

    DataOverview overview();

    void check();

    /** Builds the tables for training again from the events. */
    void rebuild();

    /** Visits of a test business never reach training, also those of the past. */
    void markTest(UUID providerId, boolean test);
}
