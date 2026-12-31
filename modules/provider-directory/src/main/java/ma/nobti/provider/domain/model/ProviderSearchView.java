package ma.nobti.provider.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "provider_search_view")
@Getter
@NoArgsConstructor
public class ProviderSearchView {

    @Id
    @Setter
    private UUID id;

    @Column(name = "name", nullable = false)
    @Setter
    private String name;

    @Column(name = "category")
    @Setter
    private String category;

    @Column(name = "rating_average")
    @Setter
    private double ratingAverage;

    @Column(name = "rating_count")
    @Setter
    private int ratingCount;

    @Column(name = "is_active")
    @Setter
    private boolean isActive;

    @Column(name = "updated_at")
    @Setter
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
}
