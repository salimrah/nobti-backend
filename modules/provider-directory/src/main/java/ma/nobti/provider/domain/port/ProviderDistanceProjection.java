package ma.nobti.provider.domain.port;

import java.util.UUID;

public interface ProviderDistanceProjection {
    UUID getId();
    Double getDistanceKm();
}
