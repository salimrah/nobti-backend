package ma.nobti.announcement.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.announcement.application.dto.AnnouncementResponse;
import ma.nobti.announcement.application.dto.CreateAnnouncementRequest;
import ma.nobti.announcement.domain.model.Announcement;
import ma.nobti.announcement.domain.port.AnnouncementRepository;
import ma.nobti.shared.domain.activity.ActivityEvent;
import ma.nobti.shared.domain.activity.ActivityLog;
import ma.nobti.shared.domain.activity.ActivityName;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AnnouncementApplicationService {

    private final AnnouncementRepository announcementRepository;
    private final ActivityLog activity;

    @Transactional
    public AnnouncementResponse createAnnouncement(UUID providerId, CreateAnnouncementRequest request) {
        Instant expiresAt = request.getExpiresAt() != null ? Instant.parse(request.getExpiresAt()) : null;
        Announcement ann = new Announcement(providerId, request.getTitle(),
            request.getMessage(), request.isImportant(), expiresAt);
        ann = announcementRepository.save(ann);
        activity.record(ActivityEvent.of(ActivityName.ANNOUNCEMENT_PUBLISHED, providerId, null, null)
                .with("important", ann.isImportant()));
        return toResponse(ann);
    }

    public List<AnnouncementResponse> getProviderAnnouncements(UUID providerId) {
        return announcementRepository
            .findByProviderIdAndExpiresAtAfterOrExpiresAtIsNullOrderByCreatedAtDesc(providerId, Instant.now())
            .stream()
            .map(this::toResponse)
            .toList();
    }

    public List<AnnouncementResponse> getAllProviderAnnouncements(UUID providerId) {
        return announcementRepository.findByProviderIdOrderByCreatedAtDesc(providerId).stream()
            .map(this::toResponse)
            .toList();
    }

    @Transactional
    public void deleteAnnouncement(UUID providerId, UUID id) {
        Announcement ann = announcementRepository.findByIdAndProviderId(id, providerId)
            .orElseThrow(() -> new NotFoundException(ErrorCode.NOT_FOUND, "Announcement not found: " + id));
        announcementRepository.delete(ann);
    }

    private AnnouncementResponse toResponse(Announcement a) {
        return new AnnouncementResponse(
            a.getId().toString(), a.getProviderId().toString(),
            a.getTitle(), a.getMessage(), a.isImportant(),
            a.getCreatedAt().toString(),
            a.getExpiresAt() != null ? a.getExpiresAt().toString() : null);
    }
}
