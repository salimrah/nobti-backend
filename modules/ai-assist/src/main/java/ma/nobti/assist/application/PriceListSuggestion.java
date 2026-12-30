package ma.nobti.assist.application;

import ma.nobti.assist.domain.SuggestedService;

import java.util.List;
import java.util.UUID;

/** Nothing of it is saved. The owner checks it and adds the services as always. */
public record PriceListSuggestion(UUID id, List<SuggestedService> services) {}
