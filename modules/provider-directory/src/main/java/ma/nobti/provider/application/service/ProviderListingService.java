package ma.nobti.provider.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.provider.application.dto.ProviderResponse;
import ma.nobti.provider.domain.model.Provider;
import ma.nobti.provider.domain.port.ProviderRepository;
import ma.nobti.provider.domain.port.ProviderSearchPort;
import ma.nobti.shared.application.dto.PagedResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lists of businesses that clients can choose from. */
@Service
@RequiredArgsConstructor
public class ProviderListingService {

    private final ProviderResponses responses;
    private final ProviderRepository providerRepository;
    private final ProviderSearchPort providerSearchPort;

    @Transactional(readOnly = true)
    public PagedResponse<ProviderResponse> searchByCategory(String category, Pageable pageable) {
        return toPagedResponse(providerRepository.findByCategory(category, withoutSort(pageable)));
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProviderResponse> searchByText(String query, Pageable pageable) {
        return toPagedResponse(providerSearchPort.search(query, withoutSort(pageable)));
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProviderResponse> getAllActive(Pageable pageable) {
        return toPagedResponse(providerRepository.findAllActive(withoutSort(pageable)));
    }

    /** The queries have a fixed order; a sort from the URL could name any column, or none that exists. */
    private static Pageable withoutSort(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
    }

    private PagedResponse<ProviderResponse> toPagedResponse(Page<Provider> page) {
        return PagedResponse.of(responses.toResponses(page.getContent()), page.getNumber(), page.getSize(), page.getTotalElements());
    }
}
