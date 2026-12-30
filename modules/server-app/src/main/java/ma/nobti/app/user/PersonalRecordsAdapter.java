package ma.nobti.app.user;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import ma.nobti.user.domain.port.PersonalRecordsPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * For the copy of their data that users can ask for. Each query takes the user id once. Leaves out secrets,
 * internal ids, and what concerns other people. New tables with personal data belong here and in
 * {@link UserDataPurgeAdapter}.
 */
@Component
@RequiredArgsConstructor
public class PersonalRecordsAdapter implements PersonalRecordsPort {

    private static final Map<String, String> QUERIES = new LinkedHashMap<>();

    static {
        QUERIES.put("appointments", """
                select a.id, p.name as provider, s.name as service, a.start_time, a.end_time, a.status, a.notes, a.created_at
                from appointment a left join provider p on p.id = a.provider_id
                left join provider_service s on s.id = a.service_id where a.user_id = ? order by a.created_at""");
        QUERIES.put("queueVisits", """
                select m.id, p.name as provider, m.group_size, m.status, m.created_at, m.actual_start_time, m.completed_time
                from queue_member m join queue q on q.id = m.queue_id left join provider p on p.id = q.provider_id
                where m.client_id = ? order by m.created_at""");
        QUERIES.put("waitlist", """
                select p.name as provider, w.status, w.created_at, w.notified_at
                from queue_waitlist w left join provider p on p.id = w.provider_id where w.client_id = ?""");
        QUERIES.put("payments", """
                select t.id, p.name as provider, t.amount, t.currency, t.status, t.refunded_amount, t.refund_reason,
                       t.created_at, t.completed_at
                from payment_transaction t left join provider p on p.id = t.provider_id
                where t.user_id = ? order by t.created_at""");
        QUERIES.put("reviews", """
                select p.name as provider, r.value, r.comment, r.created_at, r.updated_at,
                       (select json_agg(m.url) from review_media m where m.review_id = r.id) as media
                from provider_rating r left join provider p on p.id = r.provider_id where r.customer_id = ?""");
        QUERIES.put("questions", """
                select p.name as provider, a.question, a.answer, a.created_at
                from provider_qa a left join provider p on p.id = a.provider_id where a.user_id = ?""");
        QUERIES.put("favorites", """
                select p.name as provider, f.created_at
                from provider_favorite f left join provider p on p.id = f.provider_id where f.customer_id = ?""");
        QUERIES.put("serviceHistory", """
                select provider_name, service_name, completed_at, price, rating
                from user_service_history where user_id = ? order by completed_at""");
        QUERIES.put("reminders", """
                select provider_name, service_name, interval_days, next_reminder_at, active, created_at
                from service_reminder where user_id = ?""");
        QUERIES.put("loyaltyPoints", """
                select p.name as provider, l.total_points, l.updated_at
                from loyalty_points l left join provider p on p.id = l.provider_id where l.user_id = ?""");
        QUERIES.put("loyaltyHistory", """
                select p.name as provider, l.points, l.reason, l.created_at from loyalty_points_transaction l
                left join provider p on p.id = l.provider_id where l.user_id = ? order by l.created_at""");
        QUERIES.put("loyaltyRedemptions", """
                select points_spent, status, created_at from loyalty_redemption where user_id = ?""");
        QUERIES.put("giftCardsBought", """
                select p.name as provider, g.amount, g.currency, g.recipient_name, g.message, g.redeemed, g.created_at
                from gift_card g left join provider p on p.id = g.provider_id where g.buyer_id = ?""");
        QUERIES.put("giftCardsRedeemed", """
                select p.name as provider, g.amount, g.currency, g.redeemed_at
                from gift_card g left join provider p on p.id = g.provider_id where g.redeemer_id = ?""");
        QUERIES.put("referrals", """
                select code, status, reward_type, reward_claimed, created_at from referral where referrer_id = ?""");
        QUERIES.put("notifications", """
                select category, title, body, status, created_at, read_at
                from notification where user_id = ? order by created_at""");
        QUERIES.put("notificationPreferences", """
                select push_enabled, email_enabled, sms_enabled, updated_at
                from notification_preference where user_id = ?""");
        QUERIES.put("devices", """
                select platform, device_name, app_version, last_seen_at, created_at from devices where user_id = ?""");
        QUERIES.put("consents", """
                select consent_type, consent_version, granted, granted_at, revoked_at
                from user_consents where user_id = ?""");
        QUERIES.put("securityEvents", """
                select event_type, ip_address, user_agent, created_at
                from security_logs where user_id = ? order by created_at""");
        QUERIES.put("activity", """
                select e.name, e.occurred_at, p.name as provider, e.props
                from activity.subject s join activity.event e on e.subject_id = s.subject_id
                left join provider p on p.id = e.provider_id where s.user_id = ? order by e.occurred_at""");
        QUERIES.put("businesses", """
                select name, description, address, latitude, longitude, logo_url, status, created_at
                from provider where user_id = ?""");
    }

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    @Override
    public Map<String, List<Map<String, Object>>> findAll(UUID userId) {
        Map<String, List<Map<String, Object>>> records = new LinkedHashMap<>();
        QUERIES.forEach((kind, query) -> records.put(kind,
                jdbc.query("select row_to_json(record)::text from (" + query + ") record",
                        (row, i) -> parse(row.getString(1)), userId)));
        return records;
    }

    private Map<String, Object> parse(String record) {
        try {
            return json.readValue(record, new TypeReference<>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
