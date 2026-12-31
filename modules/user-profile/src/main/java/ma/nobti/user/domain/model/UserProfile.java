package ma.nobti.user.domain.model;

import jakarta.persistence.*;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Entity
@Table(name = "user_profile")
@Getter
@NoArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class UserProfile {

    private static final List<Locale> SPOKEN =
            List.of(Locale.ENGLISH, Locale.FRENCH, Locale.of("ar"), Locale.of("es"));

    @Id
    @GeneratedValue
    @EqualsAndHashCode.Include
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(length = 100)
    @Setter
    private String firstName;

    @Column(length = 100)
    @Setter
    private String lastName;

    @Setter
    private String profilePictureUrl;

    @Column(length = 10)
    private String preferredLanguage;

    @Setter
    private String displayName;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public UserProfile(UUID userId, String firstName, String lastName) {
        this.userId = userId;
        this.firstName = firstName;
        this.lastName = lastName;
        this.preferredLanguage = "en";
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    /**
     * Takes the best language that Nobti speaks from an Accept-Language header.
     *
     * @return if the language changed
     */
    public boolean chooseLanguage(String acceptLanguage) {
        Locale best;
        try {
            best = acceptLanguage == null || acceptLanguage.isBlank() ? null
                    : Locale.lookup(Locale.LanguageRange.parse(acceptLanguage), SPOKEN);
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (best == null || best.getLanguage().equals(preferredLanguage)) {
            return false;
        }
        this.preferredLanguage = best.getLanguage();
        this.updatedAt = Instant.now();
        return true;
    }

    public void update(String firstName, String lastName, String profilePictureUrl, String preferredLanguage) {
        if (firstName != null) this.firstName = firstName;
        if (lastName != null) this.lastName = lastName;
        if (profilePictureUrl != null) this.profilePictureUrl = profilePictureUrl;
        if (preferredLanguage != null) this.preferredLanguage = preferredLanguage;
        this.updatedAt = Instant.now();
    }
}
