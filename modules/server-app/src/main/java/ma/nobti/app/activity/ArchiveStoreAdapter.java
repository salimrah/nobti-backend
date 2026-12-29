package ma.nobti.app.activity;

import lombok.RequiredArgsConstructor;
import ma.nobti.activity.domain.ArchiveStore;
import ma.nobti.media.domain.port.StoragePort;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Next to the documents of the businesses, which are private too. */
@Component
@RequiredArgsConstructor
public class ArchiveStoreAdapter implements ArchiveStore {

    private final StoragePort storage;

    @Override
    public void put(String name, Path file) {
        try {
            storage.store(name, Files.readAllBytes(file), "application/vnd.apache.parquet", StoragePort.Visibility.PRIVATE);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
