package ma.nobti.provider.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "provider_search_view")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProviderSearchView {

    @Id
    private UUID id;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "category")
    private String category;

    @Column(name = "rating_average")
    private double ratingAverage;

    @Column(name = "rating_count")
    private int ratingCount;

    @Column(name = "is_active")
    private boolean isActive;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ProviderSearchView that = (ProviderSearchView) o;
        return id != null && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : 0;
    }

    public ProviderSearchView(UUID id) {
        this.id = id;
    }

    /** Copies the current state of the provider. */
    public void copy(Provider provider, double ratingAverage, long ratingCount) {
        this.name = provider.getName();
        this.category = provider.getCategory();
        this.isActive = provider.isActive();
        this.ratingAverage = ratingAverage;
        this.ratingCount = (int) ratingCount;
        this.updatedAt = Instant.now();
    }
}
