package ma.nobti.activity.application;

/**
 * @param available false while nothing is recorded; then nobody must be asked
 * @param granted   null when the person was not asked yet
 */
public record AppPermission(boolean available, Boolean granted) {}
