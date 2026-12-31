package ma.nobti.identity.domain.port;

import ma.nobti.identity.domain.model.Device;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeviceRepository {
    Device save(Device device);
    List<Device> findByUserId(UUID userId);
    Optional<Device> findByUserIdAndFcmToken(UUID userId, String fcmToken);
    Optional<Device> findByFcmToken(String fcmToken);
    void deleteByFcmToken(String fcmToken);
    void deleteByUserIdAndFcmToken(UUID userId, String fcmToken);
}
