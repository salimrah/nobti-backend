package ma.nobti.user.application.dto;

public record UpdateNotificationPreferenceRequest(
        Boolean pushEnabled,
        Boolean emailEnabled,
        Boolean smsEnabled
) {}