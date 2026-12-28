package ma.nobti.provider;

import ma.nobti.identity.application.PasswordAuthRequest;
import ma.nobti.identity.application.SignupRequest;
import ma.nobti.provider.application.dto.AddServiceRequest;
import ma.nobti.provider.application.dto.CreateProviderRequest;
import ma.nobti.provider.application.dto.NearbyProviderResponse;
import ma.nobti.provider.application.dto.ProviderResponse;
import ma.nobti.provider.application.dto.ProviderServiceResponse;
import ma.nobti.shared.AbstractIntegrationTest;
import ma.nobti.shared.application.dto.PagedResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.*;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderIntegrationTest extends AbstractIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ma.nobti.provider.domain.port.service.ProviderRepository providerRepository;

    @Test
    @DisplayName("Free-text search finds active providers by name")
    void searchFindsActiveProviderByName() {
        String token = "zzsearch" + UUID.randomUUID().toString().substring(0, 6);
        String name = "Salon " + token;
        var provider = ma.nobti.provider.domain.model.Provider.create(existingUserId(), name, "Haircut");
        provider.setStatus(ma.nobti.provider.domain.model.ProviderStatus.ACTIVE);
        providerRepository.save(provider);

        // Sanity check at the repository level first (isolates query vs HTTP).
        assertThat(providerRepository.searchActive(token,
                org.springframework.data.domain.PageRequest.of(0, 50)).getContent()).isNotEmpty();

        ResponseEntity<Map> response = restTemplate.getForEntity(
                baseUrl() + "/providers/search?q=" + token + "&size=50", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> content = (List<Map<String, Object>>) response.getBody().get("content");
        assertThat(content).anyMatch(m -> name.equals(m.get("name")));
    }

    @Test
    @DisplayName("Free-text search finds active providers by description only")
    void searchFindsActiveProviderByDescription() {
        // The token appears only in the description, so name-only matching (the old behaviour) would
        // miss it as long as no other active provider's name matches.
        String token = "zzdesc" + UUID.randomUUID().toString().substring(0, 6);
        var provider = ma.nobti.provider.domain.model.Provider.create(existingUserId(), "Generic Shop", "Haircut");
        provider.setDescription("Specialises in " + token + " treatments");
        provider.setStatus(ma.nobti.provider.domain.model.ProviderStatus.ACTIVE);
        providerRepository.save(provider);

        var results = providerRepository.searchActive(token,
                org.springframework.data.domain.PageRequest.of(0, 50)).getContent();

        assertThat(results)
                .extracting(ma.nobti.provider.domain.model.Provider::getName)
                .contains("Generic Shop");
    }

    @Test
    @DisplayName("Name matches rank above description-only matches")
    void searchRanksNameMatchesFirst() {
        String token = "zzrank" + UUID.randomUUID().toString().substring(0, 6);

        var nameMatch = ma.nobti.provider.domain.model.Provider.create(existingUserId(), "Shop " + token, "Haircut");
        nameMatch.setStatus(ma.nobti.provider.domain.model.ProviderStatus.ACTIVE);
        providerRepository.save(nameMatch);

        // Saved second, so only a relevance ranking (not created-at) can put the name match first.
        var descMatch = ma.nobti.provider.domain.model.Provider.create(existingUserId(), "Other Place", "Haircut");
        descMatch.setDescription("We offer " + token + " services");
        descMatch.setStatus(ma.nobti.provider.domain.model.ProviderStatus.ACTIVE);
        providerRepository.save(descMatch);

        var results = providerRepository.searchActive(token,
                org.springframework.data.domain.PageRequest.of(0, 50)).getContent();

        assertThat(results).isNotEmpty();
        assertThat(results.get(0).getName()).isEqualTo("Shop " + token);
    }

    private String accessToken;
    private UUID providerId;

    private String baseUrl() {
        return "http://localhost:" + port + "/api/v1";
    }

    private HttpHeaders authHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + accessToken);
        return headers;
    }

    @BeforeEach
    void setUp() {
        signupAndLogin();
        createProvider();
    }

    private void signupAndLogin() {
        String email = "provider-test-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        SignupRequest signupRequest = new SignupRequest(email, "ProviderTest123!", "Provider", "Tester");
        ResponseEntity<Map> signupResponse = restTemplate.postForEntity(baseUrl() + "/auth/signup", signupRequest, Map.class);
        assertThat(signupResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        verifyEmail(UUID.fromString((String) signupResponse.getBody().get("userId")));

        PasswordAuthRequest loginRequest = new PasswordAuthRequest(email, "ProviderTest123!", null);
        ResponseEntity<Map> loginResponse = restTemplate.postForEntity(baseUrl() + "/auth/login", loginRequest, Map.class);
        assertThat(loginResponse.getBody()).isNotNull();
        this.accessToken = (String) loginResponse.getBody().get("accessToken");
    }

    private void createProvider() {
        CreateProviderRequest request = new CreateProviderRequest(
                "Integration Test Provider",
                "A provider for integration testing",
                "Hair Salon",
                "456 Test Ave",
                33.5731,
                -7.5898,
                null,
                null
        , null);

        HttpEntity<CreateProviderRequest> entity = new HttpEntity<>(request, authHeaders());
        ResponseEntity<ProviderResponse> response = restTemplate.postForEntity(baseUrl() + "/providers/self", entity, ProviderResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        this.providerId = response.getBody().id();
    }

    @Test
    @DisplayName("After provider creation, user should have both USER and PROVIDER roles")
    void providerCreation_assignsProviderRole() {
        HttpEntity<Void> entity = new HttpEntity<>(authHeaders());
        ResponseEntity<Map> meResponse = restTemplate.exchange(
                baseUrl() + "/users/me", HttpMethod.GET, entity, Map.class);

        assertThat(meResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meResponse.getBody()).isNotNull();
        List<String> roles = (List<String>) meResponse.getBody().get("roles");
        assertThat(roles).contains("USER", "PROVIDER");
    }

    @Test
    @DisplayName("Should get all active providers (paginated)")
    void getAllProviders() {
        ResponseEntity<PagedResponse> response = restTemplate.getForEntity(
                baseUrl() + "/providers",
                PagedResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        PagedResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.content()).isNotNull();
    }

    @Test
    @DisplayName("A pending provider is not exposed by public discovery")
    void getProviderById_hidesPendingProvider() {
        // Newly created providers are PENDING; public discovery must return 404 (not leak the
        // record or its coordinates). The owner still sees it via /providers/self.
        ResponseEntity<ProviderResponse> response = restTemplate.getForEntity(
                baseUrl() + "/providers/" + providerId,
                ProviderResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("Should search providers by category")
    void searchByCategory() {
        ResponseEntity<PagedResponse> response = restTemplate.getForEntity(
                baseUrl() + "/providers/search?category=Hair+Salon",
                PagedResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("Should get my provider profile")
    void getMyProvider() {
        HttpEntity<Void> entity = new HttpEntity<>(authHeaders());

        ResponseEntity<ProviderResponse> response = restTemplate.exchange(
                baseUrl() + "/providers/self",
                HttpMethod.GET,
                entity,
                ProviderResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().name()).isEqualTo("Integration Test Provider");
    }

    @Test
    @DisplayName("Should update provider profile")
    void updateProvider() {
        CreateProviderRequest request = new CreateProviderRequest(
                "Updated Provider Name",
                "Updated description",
                "Barber Shop",
                "789 New St",
                33.5731,
                -7.5898,
                null,
                null
        , null);

        HttpEntity<CreateProviderRequest> entity = new HttpEntity<>(request, authHeaders());

        ResponseEntity<ProviderResponse> response = restTemplate.exchange(
                baseUrl() + "/providers/self",
                HttpMethod.PUT,
                entity,
                ProviderResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().name()).isEqualTo("Updated Provider Name");
    }

    @Test
    @DisplayName("Should add service to provider")
    void addService() {
        AddServiceRequest request = new AddServiceRequest("Haircut", Duration.ofMinutes(30), BigDecimal.valueOf(50.0), null);

        HttpEntity<AddServiceRequest> entity = new HttpEntity<>(request, authHeaders());

        ResponseEntity<ProviderServiceResponse> response = restTemplate.postForEntity(
                baseUrl() + "/providers/self/services",
                entity,
                ProviderServiceResponse.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        ProviderServiceResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.name()).isEqualTo("Haircut");
    }

    @Test
    @DisplayName("Should get my services")
    void getMyServices() {
        addService();

        HttpEntity<Void> entity = new HttpEntity<>(authHeaders());

        ParameterizedTypeReference<List<ProviderServiceResponse>> typeRef = new ParameterizedTypeReference<>() {};
        ResponseEntity<List<ProviderServiceResponse>> response = restTemplate.exchange(
                baseUrl() + "/providers/self/services",
                HttpMethod.GET,
                entity,
                typeRef
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotEmpty();
    }

    @Test
    @DisplayName("Should get nearby providers")
    void getNearbyProviders() {
        // /providers/nearby returns a paged object, not a bare array.
        ResponseEntity<Map> response = restTemplate.getForEntity(
                baseUrl() + "/providers/nearby?lat=33.5731&lon=-7.5898&radiusKm=10",
                Map.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("Should get service categories")
    void getCategories() {
        ResponseEntity<List> response = restTemplate.exchange(
                baseUrl() + "/providers/self/categories",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders()),
                List.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
