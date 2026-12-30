package ma.nobti.activity.application;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** @param version of the question that the person answered */
public record AppPermissionRequest(@NotNull Boolean granted,
                                   @NotNull @Pattern(regexp = "[A-Za-z0-9.-]{1,20}") String version) {}
