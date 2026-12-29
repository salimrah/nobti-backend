package ma.nobti.identity.infra.adapter;

import org.springframework.transaction.annotation.Transactional;
import ma.nobti.identity.domain.model.Device;
import ma.nobti.identity.domain.repository.DeviceRepository;
import ma.nobti.shared.domain.port.FcmTokenQueryPort;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Component
public class FcmTokenQueryPortAdapter implements FcmTokenQueryPort {

    private final DeviceRepository deviceRepository;

    public FcmTokenQueryPortAdapter(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    @Override
    public List<String> findFcmTokensByUserId(UUID userId) {
        return deviceRepository.findByUserId(userId).stream()
                .map(Device::getFcmToken)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }

    @Override
    @Transactional
    public void invalidateToken(String fcmToken) {
        deviceRepository.findByFcmToken(fcmToken)
                .ifPresent(d -> deviceRepository.deleteByUserIdAndFcmToken(d.getUser().getId(), fcmToken));
    }
}
