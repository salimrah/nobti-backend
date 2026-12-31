package ma.nobti.reminder.application.service;

import ma.nobti.reminder.application.dto.CreateReminderRequest;
import ma.nobti.reminder.application.dto.ReminderResponse;
import ma.nobti.reminder.application.dto.UpdateReminderRequest;
import ma.nobti.reminder.domain.model.ServiceReminder;
import ma.nobti.reminder.domain.port.ServiceReminderRepository;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class ReminderApplicationService {

    private final ServiceReminderRepository reminderRepository;

    public ReminderApplicationService(ServiceReminderRepository reminderRepository) {
        this.reminderRepository = reminderRepository;
    }

    public ReminderResponse create(UUID userId, CreateReminderRequest request) {
        ServiceReminder reminder = new ServiceReminder(
            userId,
            request.providerId(),
            request.serviceId(),
            request.providerName(),
            request.serviceName(),
            request.intervalDays()
        );
        reminder = reminderRepository.save(reminder);
        return toResponse(reminder);
    }

    @Transactional(readOnly = true)
    public List<ReminderResponse> getByUserId(UUID userId) {
        return reminderRepository.findByUserId(userId).stream()
            .map(this::toResponse)
            .toList();
    }

    public ReminderResponse update(UUID userId, UUID reminderId, UpdateReminderRequest request) {
        ServiceReminder reminder = findOwned(userId, reminderId);
        if (request.intervalDays() != null) {
            reminder.updateInterval(request.intervalDays());
        }
        if (Boolean.TRUE.equals(request.active())) {
            reminder.resume();
        } else if (Boolean.FALSE.equals(request.active())) {
            reminder.pause();
        }
        reminder = reminderRepository.save(reminder);
        return toResponse(reminder);
    }

    public void delete(UUID userId, UUID reminderId) {
        ServiceReminder reminder = findOwned(userId, reminderId);
        reminderRepository.delete(reminder);
    }

    private ServiceReminder findOwned(UUID userId, UUID reminderId) {
        ServiceReminder reminder = reminderRepository.findById(reminderId)
            .orElseThrow(() -> new NotFoundException(ErrorCode.NOT_FOUND, "Reminder not found"));
        if (!reminder.getUserId().equals(userId)) {
            throw new AccessDeniedException("Access denied");
        }
        return reminder;
    }

    private ReminderResponse toResponse(ServiceReminder r) {
        return new ReminderResponse(
            r.getId(),
            r.getProviderId(),
            r.getServiceId(),
            r.getProviderName(),
            r.getServiceName(),
            r.getIntervalDays(),
            r.getNextReminderAt(),
            r.isActive(),
            r.getCreatedAt()
        );
    }
}
