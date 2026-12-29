package ma.nobti.app.user;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.domain.port.UserDataPurgePort;
import ma.nobti.media.domain.port.StoragePort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deletes what only concerns the user, and empties the personal fields of records that others still need
 * (payments, bookings, ratings, queue history). AccountDeletionRegressionTest fails when a new table
 * keeps a user id that is not handled here.
 */
@Component
@RequiredArgsConstructor
public class UserDataPurgeAdapter implements UserDataPurgePort {

    /** An object key as created by StorageController, at the end of a stored URL. */
    private static final Pattern OBJECT_KEY = Pattern.compile(
            "(?:avatars|portfolio|reviews|documents|general)/\\d{4}/\\d{2}/[0-9a-fA-F-]{36}\\.[a-z0-9]{2,5}$");

    private static final List<String> USER_STATEMENTS = List.of(
            "DELETE FROM refresh_tokens WHERE user_id = ?",
            "DELETE FROM user_identities WHERE user_id = ?",
            "DELETE FROM credential_passwords WHERE user_id = ?",
            "DELETE FROM credential_passkeys WHERE user_id = ?",
            "DELETE FROM credential_totp WHERE user_id = ?",
            "DELETE FROM credential_recovery_codes WHERE user_id = ?",
            "DELETE FROM user_totp_secret WHERE user_id = ?",
            "DELETE FROM verification_challenges WHERE user_id = ?",
            "DELETE FROM account_link_events WHERE user_id = ?",
            "DELETE FROM user_consents WHERE user_id = ?",
            "DELETE FROM devices WHERE user_id = ?",
            // The recorded events stay, but belong to nobody.
            "DELETE FROM activity.subject WHERE user_id = ?",
            "DELETE FROM user_role WHERE user_id = ?",
            "DELETE FROM user_profile WHERE user_id = ?",
            "DELETE FROM user_view WHERE id = ?",
            "DELETE FROM user_service_history WHERE user_id = ?",
            "DELETE FROM service_reminder WHERE user_id = ?",
            "DELETE FROM queue_waitlist WHERE client_id = ?",
            "DELETE FROM provider_favorite WHERE customer_id = ?",
            "DELETE FROM provider_qa WHERE user_id = ?",
            "DELETE FROM loyalty_redemption WHERE user_id = ?",
            "DELETE FROM loyalty_points_transaction WHERE user_id = ?",
            "DELETE FROM loyalty_points WHERE user_id = ?",
            "DELETE FROM notification_preference WHERE user_id = ?",
            "DELETE FROM notification_channel_preference WHERE user_id = ?",
            "DELETE FROM notification_setting WHERE user_id = ?",
            "DELETE FROM notification_digest_entry WHERE user_id = ?",
            "DELETE FROM notification_event WHERE notification_id IN (SELECT id FROM notification WHERE user_id = ?)",
            "DELETE FROM notification WHERE user_id = ?",
            // Messages to a business with the name of the client.
            "DELETE FROM notification_event WHERE notification_id IN "
                    + "(SELECT id FROM notification WHERE data->>'clientId' = CAST(? AS uuid)::text)",
            "DELETE FROM notification WHERE data->>'clientId' = CAST(? AS uuid)::text",
            "DELETE FROM review_media WHERE review_id IN (SELECT id FROM provider_rating WHERE customer_id = ?)",
            "UPDATE provider_rating SET comment = NULL WHERE customer_id = ?",
            "UPDATE appointment SET notes = NULL WHERE user_id = ?",
            "UPDATE gift_card SET recipient_name = NULL, message = NULL WHERE buyer_id = ?",
            "UPDATE security_logs SET ip_address = NULL, user_agent = NULL, payload = NULL WHERE user_id = ?",
            "UPDATE provider_employee SET user_id = NULL WHERE user_id = ?");

    private static final List<String> PROVIDER_STATEMENTS = List.of(
            "DELETE FROM announcement WHERE provider_id = ?",
            "DELETE FROM provider_media WHERE provider_id = ?",
            "DELETE FROM provider_document WHERE provider_id = ?",
            "DELETE FROM provider_network WHERE provider_id = ?",
            "DELETE FROM provider_network WHERE partner_id = ?",
            "DELETE FROM provider_search_view WHERE id = ?",
            "UPDATE provider_employee SET name = 'Deleted employee', is_active = false WHERE provider_id = ?",
            "UPDATE provider_location SET name = 'Deleted location', address = NULL, phone = NULL, "
                    + "latitude = NULL, longitude = NULL, is_active = false WHERE provider_id = ?",
            "UPDATE provider SET name = 'Deleted provider', description = NULL, logo_url = NULL, address = NULL, "
                    + "latitude = NULL, longitude = NULL, search_vector = NULL WHERE id = ?");

    private static final String FILES = """
            SELECT profile_picture_url FROM user_profile WHERE user_id = ?
            UNION SELECT m.url FROM review_media m JOIN provider_rating r ON r.id = m.review_id WHERE r.customer_id = ?
            UNION SELECT logo_url FROM provider WHERE user_id = ?
            UNION SELECT m.url FROM provider_media m JOIN provider p ON p.id = m.provider_id WHERE p.user_id = ?
            UNION SELECT d.object_key FROM provider_document d JOIN provider p ON p.id = d.provider_id WHERE p.user_id = ?
            """;

    private static final String FILE_IN_USE = """
            SELECT EXISTS (SELECT 1 FROM user_profile WHERE profile_picture_url LIKE ?)
                OR EXISTS (SELECT 1 FROM review_media WHERE url LIKE ?)
                OR EXISTS (SELECT 1 FROM provider WHERE logo_url LIKE ?)
                OR EXISTS (SELECT 1 FROM provider_media WHERE url LIKE ?)
                OR EXISTS (SELECT 1 FROM provider_document WHERE object_key LIKE ?)
            """;

    private final JdbcTemplate jdbc;
    private final StoragePort storage;

    @Override
    @Transactional
    public void purge(UUID userId) {
        List<String> files = jdbc.queryForList(FILES, String.class, userId, userId, userId, userId, userId);
        List<UUID> providerIds = jdbc.queryForList("SELECT id FROM provider WHERE user_id = ?", UUID.class, userId);

        USER_STATEMENTS.forEach(sql -> jdbc.update(sql, userId));
        providerIds.forEach(id -> PROVIDER_STATEMENTS.forEach(sql -> jdbc.update(sql, id)));

        files.stream().filter(Objects::nonNull).map(OBJECT_KEY::matcher).filter(Matcher::find).map(Matcher::group)
                .distinct().filter(key -> !isInUse(key)).forEach(storage::delete);
    }

    /** Users submit these URLs themselves, so one may point to a file that belongs to someone else. */
    private boolean isInUse(String key) {
        String pattern = "%" + key;
        return Boolean.TRUE.equals(jdbc.queryForObject(FILE_IN_USE, Boolean.class,
                pattern, pattern, pattern, pattern, pattern));
    }
}
