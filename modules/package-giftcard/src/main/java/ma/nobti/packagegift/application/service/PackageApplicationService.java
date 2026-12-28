package ma.nobti.packagegift.application.service;

import lombok.RequiredArgsConstructor;
import ma.nobti.packagegift.application.dto.CreatePackageRequest;
import ma.nobti.packagegift.application.dto.PackageResponse;
import ma.nobti.packagegift.application.dto.UpdatePackageRequest;
import ma.nobti.packagegift.domain.model.PackageServiceItem;
import ma.nobti.packagegift.domain.model.ServicePackage;
import ma.nobti.packagegift.domain.port.ServicePackageRepository;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PackageApplicationService {

    private final ServicePackageRepository packageRepository;

    @Transactional
    public PackageResponse createPackage(UUID providerId, CreatePackageRequest request) {
        ServicePackage pkg = new ServicePackage(providerId, request.getName(),
            request.getPrice(), request.getOriginalPrice(), request.getValidDays());
        pkg.setDescription(request.getDescription());

        if (request.getServiceItems() != null) {
            for (var item : request.getServiceItems()) {
                pkg.addServiceItem(item.getServiceId(), item.getQuantity());
            }
        }

        pkg = packageRepository.save(pkg);
        return toResponse(pkg);
    }

    @Transactional(readOnly = true)
    public List<PackageResponse> getProviderPackages(UUID providerId) {
        return packageRepository.findByProviderId(providerId).stream()
            .map(this::toResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public List<PackageResponse> getActiveProviderPackages(UUID providerId) {
        return packageRepository.findByProviderIdAndActive(providerId, true).stream()
            .map(this::toResponse)
            .toList();
    }

    @Transactional
    public PackageResponse updatePackage(UUID packageId, UUID providerId, UpdatePackageRequest request) {
        ServicePackage pkg = requireOwnedPackage(packageId, providerId);
        pkg.update(request.getName(), request.getDescription(),
            request.getPrice(), request.getOriginalPrice(),
            request.getValidDays() != null ? request.getValidDays() : 0);
        pkg = packageRepository.save(pkg);
        return toResponse(pkg);
    }

    @Transactional
    public void deactivatePackage(UUID packageId, UUID providerId) {
        ServicePackage pkg = requireOwnedPackage(packageId, providerId);
        pkg.deactivate();
        packageRepository.save(pkg);
    }

    private ServicePackage requireOwnedPackage(UUID packageId, UUID providerId) {
        ServicePackage pkg = packageRepository.findById(packageId)
            .orElseThrow(() -> new NotFoundException(ErrorCode.NOT_FOUND, "Package not found: " + packageId));
        if (!pkg.getProviderId().equals(providerId)) {
            throw new org.springframework.security.access.AccessDeniedException("Not the provider of this package");
        }
        return pkg;
    }

    private PackageResponse toResponse(ServicePackage pkg) {
        List<PackageResponse.ServiceItemResponse> items = pkg.getServiceItems().stream()
            .map(item -> new PackageResponse.ServiceItemResponse(
                item.getServiceId().toString(), item.getQuantity()))
            .toList();

        return new PackageResponse(
            pkg.getId().toString(), pkg.getProviderId().toString(),
            pkg.getName(), pkg.getDescription(),
            pkg.getPrice(), pkg.getOriginalPrice(),
            pkg.getValidDays(), pkg.isActive(), items);
    }
}
