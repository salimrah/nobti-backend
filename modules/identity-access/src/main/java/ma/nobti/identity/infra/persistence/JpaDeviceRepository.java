package ma.nobti.identity.infra.persistence;

import ma.nobti.identity.domain.model.Device;
import ma.nobti.identity.domain.port.DeviceRepository;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JpaDeviceRepository extends JpaRepository<Device, UUID>, DeviceRepository {
}
