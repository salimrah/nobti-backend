package ma.noba.app.review;

import lombok.RequiredArgsConstructor;
import ma.noba.media.domain.port.ReviewAuthorPort;
import ma.noba.provider.domain.model.ProviderRating;
import ma.noba.provider.domain.port.service.ProviderRatingRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ReviewAuthorAdapter implements ReviewAuthorPort {

    private final ProviderRatingRepository ratings;

    @Override
    public Optional<UUID> findAuthorId(UUID reviewId) {
        return ratings.findById(reviewId).map(ProviderRating::getCustomerId);
    }
}
