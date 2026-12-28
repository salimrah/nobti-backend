package ma.nobti.packagegift.application.service;

import ma.nobti.shared.domain.Brand;
import ma.nobti.shared.domain.PlatformCurrency;
import lombok.RequiredArgsConstructor;
import ma.nobti.packagegift.application.dto.GiftCardResponse;
import ma.nobti.packagegift.application.dto.PurchaseGiftCardRequest;
import ma.nobti.packagegift.domain.model.GiftCard;
import ma.nobti.packagegift.domain.port.GiftCardRepository;
import ma.nobti.packagegift.domain.port.GiftCardPaymentPort;
import ma.nobti.shared.domain.exception.BusinessException;
import ma.nobti.shared.domain.exception.ErrorCode;
import ma.nobti.shared.domain.exception.NotFoundException;
import ma.nobti.shared.domain.exception.ValidationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class GiftCardApplicationService {

    private final GiftCardRepository giftCardRepository;
    private final GiftCardPaymentPort paymentPort;
    private final Brand brand;
    private final SecureRandom secureRandom = new SecureRandom();

    @Transactional
    public GiftCardResponse purchaseGiftCard(UUID buyerId, PurchaseGiftCardRequest request) {
        // Issuance is gated on a verified, owned, matching SUCCEEDED payment. Without this, a
        // gift card could be minted from a client-supplied amount with no payment at all.
        GiftCardPaymentPort.VerifiedPayment payment = paymentPort.findVerifiedPayment(request.getPaymentTransactionId())
            .orElseThrow(() -> new ValidationException(ErrorCode.VALIDATION_ERROR, "Payment transaction not found"));

        if (!payment.succeeded()) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "Gift card purchase requires a successful payment");
        }
        if (!payment.userId().equals(buyerId)) {
            throw new AccessDeniedException("Payment does not belong to the buyer");
        }
        if (!payment.providerId().equals(request.getProviderId())) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "Payment provider does not match the gift card provider");
        }
        if (payment.serviceId() != null) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "This payment was made for a service");
        }
        if (!PlatformCurrency.CODE.equalsIgnoreCase(payment.currency())) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "Payment currency is not supported");
        }
        if (payment.amount() == null || payment.amount().compareTo(request.getAmount()) != 0) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "Payment amount does not match the gift card amount");
        }
        if (giftCardRepository.existsByPaymentTransactionId(payment.id())) {
            throw new ValidationException(ErrorCode.VALIDATION_ERROR, "This payment has already been used for a gift card");
        }

        String code = generateCode();
        GiftCard giftCard = new GiftCard(request.getProviderId(), buyerId, payment.amount(),
            PlatformCurrency.CODE, code);
        giftCard.setRecipientInfo(request.getRecipientName(), request.getMessage());
        giftCard.setPaymentTransactionId(payment.id());
        giftCard = giftCardRepository.save(giftCard);
        return toResponse(giftCard);
    }

    @Transactional
    public GiftCardResponse redeemGiftCard(UUID redeemerId, String code) {
        GiftCard giftCard = giftCardRepository.findByCode(code)
            .orElseThrow(() -> new NotFoundException(ErrorCode.NOT_FOUND, "Gift card not found"));

        if (giftCard.isRedeemed()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "Gift card already redeemed");
        }

        giftCard.redeem(redeemerId);
        giftCard = giftCardRepository.save(giftCard);
        return toResponse(giftCard);
    }

    public List<GiftCardResponse> getMyPurchasedGifts(UUID buyerId) {
        return giftCardRepository.findByBuyerId(buyerId).stream()
            .map(this::toResponse)
            .toList();
    }

    private String generateCode() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder code = new StringBuilder(brand.codePrefix()).append('-');
        for (int i = 0; i < 8; i++) {
            if (i == 4) code.append('-');
            code.append(chars.charAt(secureRandom.nextInt(chars.length())));
        }
        return code.toString();
    }

    private GiftCardResponse toResponse(GiftCard gc) {
        return new GiftCardResponse(
            gc.getId().toString(), gc.getProviderId().toString(),
            gc.getBuyerId().toString(),
            gc.getRedeemerId() != null ? gc.getRedeemerId().toString() : null,
            gc.getRecipientName(), gc.getAmount(), gc.getCurrency(), gc.getCode(),
            gc.getMessage(), gc.isRedeemed(),
            gc.getRedeemedAt() != null ? gc.getRedeemedAt().toString() : null,
            gc.getCreatedAt().toString());
    }
}
