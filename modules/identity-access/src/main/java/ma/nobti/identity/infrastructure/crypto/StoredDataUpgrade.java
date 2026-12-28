package ma.nobti.identity.infrastructure.crypto;

import lombok.RequiredArgsConstructor;
import ma.nobti.identity.infrastructure.hash.HmacHashService;
import ma.nobti.shared.domain.crypto.AesGcmCrypto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Brings stored hashes and encrypted values to the current form and key. Runs before the application accepts
 * requests, because an account cannot be found by its old hash. Does nothing when all is up to date.
 *
 * <p>Versions before this one cannot read the result: to go back to one, also restore the database.
 */
@Component
@RequiredArgsConstructor
public class StoredDataUpgrade implements SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(StoredDataUpgrade.class);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final HmacHashService hashes;

    @Override
    public void afterSingletonsInstantiated() {
        transaction.executeWithoutResult(status -> {
            String oldHash = "~ '^[0-9a-f]{64}$'";
            convert("users", "primary_email_hash", oldHash, hashes::fromSha256);
            convert("users", "primary_phone_hash", oldHash, hashes::fromSha256);
            convert("user_identities", "identifier_hash", oldHash, hashes::fromSha256);
            convert("verification_challenges", "code_hash", oldHash, hashes::fromSha256);

            String otherKey = "not like '" + AesGcmCrypto.currentPrefix() + "%'";
            UnaryOperator<String> reEncrypt = value -> AesGcmCrypto.encrypt(AesGcmCrypto.decrypt(value));
            convert("users", "primary_email", otherKey, reEncrypt);
            convert("users", "primary_phone", otherKey, reEncrypt);
            convert("user_identities", "identifier_encrypted", otherKey, reEncrypt);
            convert("user_totp_secret", "secret", otherKey, reEncrypt);
        });
    }

    private boolean hasCurrentValue(String table, String column) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from " + table + " where " + column
                + " like ?)", Boolean.class, AesGcmCrypto.currentPrefix() + "%"));
    }

    private void convert(String table, String column, String condition, UnaryOperator<String> conversion) {
        List<Object[]> updates = new ArrayList<>();
        int[] failed = new int[1];
        // ctid is the place of the row, which only changes when the row is updated.
        jdbc.query("select ctid::text, " + column + " from " + table + " where " + column + " " + condition
                + " for update", row -> {
            try {
                updates.add(new Object[]{conversion.apply(row.getString(2)), row.getString(1)});
            } catch (IllegalStateException e) {
                failed[0]++;
            }
        });
        if (failed[0] > 0 && updates.isEmpty() && !hasCurrentValue(table, column)) {
            throw new IllegalStateException("None of the " + failed[0] + " old values in " + table + "." + column
                    + " can be decrypted. Check SECURITY_PII_SECRET_B64 and SECURITY_PII_PREVIOUS_KEYS.");
        }
        jdbc.batchUpdate("update " + table + " set " + column + " = ? where ctid = ?::tid", updates);
        if (!updates.isEmpty()) {
            log.info("Converted {} values in {}.{}", updates.size(), table, column);
        }
        if (failed[0] > 0) {
            log.error("{} values in {}.{} cannot be decrypted and were left as they are", failed[0], table, column);
        }
    }
}
