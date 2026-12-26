package com.krikbuzz.live.push;

import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Owns validation and persistence rules for a signed-in fan's browser subscription. */
@Service
public class PushSubscriptionService {
    private final PushSubscriptionRepository repository;

    public PushSubscriptionService(PushSubscriptionRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void subscribe(long userId, String endpoint, String p256dh, String auth) {
        validateEndpoint(endpoint);
        var existing = repository.findByEndpoint(endpoint);
        if (existing.isPresent()) {
            existing.get().update(userId, p256dh, auth);
        } else {
            repository.save(new PushSubscription(userId, endpoint, p256dh, auth));
        }
    }

    @Transactional
    public void unsubscribe(long userId, String endpoint) {
        validateEndpoint(endpoint);
        repository.findByEndpoint(endpoint)
                .filter(subscription -> subscription.getUserId() == userId)
                .ifPresent(repository::delete);
    }

    private void validateEndpoint(String value) {
        try {
            URI endpoint = URI.create(value);
            String host = endpoint.getHost() == null ? "" : endpoint.getHost().toLowerCase(java.util.Locale.ROOT);
            boolean trustedPushHost = host.equals("fcm.googleapis.com")
                    || host.equals("updates.push.services.mozilla.com")
                    || host.equals("web.push.apple.com")
                    || host.endsWith(".push.apple.com")
                    || host.equals("notify.windows.com")
                    || host.endsWith(".notify.windows.com");
            boolean standardPort = endpoint.getPort() == -1 || endpoint.getPort() == 443;
            if (!"https".equalsIgnoreCase(endpoint.getScheme()) || endpoint.getHost() == null
                    || endpoint.getUserInfo() != null || !standardPort || !trustedPushHost) {
                throw new IllegalArgumentException("Untrusted push endpoint");
            }
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Push endpoint must use HTTPS on a supported browser push service");
        }
    }
}
