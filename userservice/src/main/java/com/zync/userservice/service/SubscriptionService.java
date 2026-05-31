package com.zync.userservice.service;

import com.zync.userservice.dto.response.SubscriptionResponse;
import com.zync.userservice.dto.response.UpgradeResponse;
import com.zync.common.exception.ApiException;
import com.zync.common.exception.ErrorCode;
import com.zync.userservice.model.entity.Subscription;
import com.zync.userservice.model.enums.Tier;
import com.zync.userservice.repository.SubscriptionRepository;
import com.zync.userservice.kafka.UserEventPublisher;
import com.zync.common.tracing.Traced;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service @RequiredArgsConstructor
public class SubscriptionService {
    private final SubscriptionRepository subscriptionRepository;
    private final UserEventPublisher userEventPublisher;

    /** #38 — GET /subscriptions/me */
    @Traced("getCurrentPlan")
    public SubscriptionResponse getCurrentPlan(String userId) {
        Subscription sub = subscriptionRepository.findByUserId(userId).orElseThrow(() -> new ApiException(ErrorCode.SUBSCRIPTION_NOT_FOUND));
        boolean isPremium = sub.getTier() == Tier.PREMIUM;
        return SubscriptionResponse.builder().tier(sub.getTier().name()).status(sub.getStatus().name())
                .startedAt(sub.getStartedAt()).expiresAt(sub.getExpiresAt()).paymentRef(sub.getPaymentRef())
                .limits(SubscriptionResponse.Limits.builder().messagesPerMin(isPremium ? 300 : 60)
                        .searchScope(isPremium ? "GLOBAL" : "CONVERSATION").maxFileSize(isPremium ? "500MB" : "25MB")
                        .refreshTokenDays(isPremium ? 30 : 7).build()).build();
    }

    /** #39 — POST /subscriptions/upgrade */
    @Transactional @Traced("initiateUpgrade")
    public UpgradeResponse initiateUpgrade(String userId) {
        String paymentIntentId = "pi_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String clientSecret = paymentIntentId + "_secret_" + UUID.randomUUID().toString().substring(0, 8);
        return UpgradeResponse.builder().paymentIntentId(paymentIntentId).clientSecret(clientSecret)
                .amount(999).currency("INR").redirectUrl("https://billing.zync.io/checkout/" + paymentIntentId).build();
    }
}
