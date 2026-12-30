package ma.nobti.activity.domain;

import java.nio.file.Path;

/** Keeps the files for training. Never where the public can read them. */
public interface ArchiveStore {

    /** A file with the same name is replaced. */
    void put(String name, Path file);
}
