package ma.nobti.identity.infrastructure.adapter;

import ma.nobti.identity.domain.model.Device;
import ma.nobti.identity.domain.port.DeviceCommandPort;
import ma.nobti.identity.domain.repository.DeviceRepository;
import ma.nobti.identity.domain.repository.UserRepository;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
public class DeviceCommandAdapter implements DeviceCommandPort {

    private final DeviceRepository deviceRepository;
    private final UserRepository userRepository;

    public DeviceCommandAdapter(DeviceRepository deviceRepository, UserRepository userRepository) {
        this.deviceRepository = deviceRepository;
        this.userRepository = userRepository;
    }

    @Override
    public void registerDevice(UUID userId, String fcmToken, String platform) {
        // The token stands for the phone. Whoever used it before must not get messages there any more.
        deviceRepository.deleteByFcmToken(fcmToken);
        var user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.USER_NOT_FOUND, "User not found"));
        var device = Device.builder()
                .user(user)
                .fcmToken(fcmToken)
                .platform(platform)
                .lastSeenAt(Instant.now())
                .build();
        deviceRepository.save(device);
    }

    @Override
    public void unregisterDevice(UUID userId, String fcmToken) {
        deviceRepository.deleteByUserIdAndFcmToken(userId, fcmToken);
    }
}
