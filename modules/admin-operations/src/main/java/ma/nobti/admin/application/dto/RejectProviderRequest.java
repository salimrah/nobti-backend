package ma.nobti.admin.application.dto;

import jakarta.validation.constraints.Size;

/** @param reason what the owner must correct; the owner reads it */
public record RejectProviderRequest(@Size(max = 500) String reason) {}
