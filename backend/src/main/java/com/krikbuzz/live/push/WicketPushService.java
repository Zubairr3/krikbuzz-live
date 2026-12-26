package com.krikbuzz.live.push;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.event.BallAppendedEvent;
import java.security.Security;
import java.util.Base64;
import java.util.List;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import org.bouncycastle.jce.ECNamedCurveTable;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.jce.spec.ECPublicKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
public class WicketPushService {
    private static final Logger log = LoggerFactory.getLogger(WicketPushService.class);
    private final PushSubscriptionRepository repository;
    private final String publicKey, privateKey, subject;
    private final ObjectMapper json;
    public WicketPushService(PushSubscriptionRepository repository, ObjectMapper json,
            @Value("${app.push.vapid.public-key:}") String publicKey,
            @Value("${app.push.vapid.private-key:}") String privateKey,
            @Value("${app.push.vapid.subject:mailto:admin@example.com}") String subject) {
        this.repository=repository; this.json=json; this.publicKey=publicKey; this.privateKey=privateKey; this.subject=subject;
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME)==null) Security.addProvider(new BouncyCastleProvider());
    }
    public String publicKey(){return publicKey;}
    public boolean configured() {
        return publicKey != null && !publicKey.isBlank() && privateKey != null && !privateKey.isBlank();
    }
    @EventListener
    public void onBall(BallAppendedEvent event) {
        var b=event.ball(); if(!b.wicket() || publicKey.isBlank() || privateKey.isBlank()) return;
        Thread.ofVirtual().name("wicket-push-"+b.seq()).start(()->send(b.matchId(),b.batter(),b.commentary()));
    }
    private void send(String matchId,String batter,String commentary) {
        try {
            PushService push=new PushService(publicKey,privateKey,subject);
            List<PushSubscription> subscriptions=repository.findAll();
            for(var s:subscriptions) try {
                byte[] encoded=Base64.getUrlDecoder().decode(s.getP256dh());
                var spec=ECNamedCurveTable.getParameterSpec("secp256r1");
                var point=spec.getCurve().decodePoint(encoded);
                var key=new ECPublicKeySpec(point,spec);
                var factory=java.security.KeyFactory.getInstance("ECDH",BouncyCastleProvider.PROVIDER_NAME);
                var userKey=factory.generatePublic(key);
                String payload=json.writeValueAsString(java.util.Map.of(
                        "title", "Wicket alert: " + matchId,
                        "body", batter + ": " + (commentary == null ? "A wicket falls" : commentary)));
                push.send(new Notification(s.getEndpoint(),userKey,Base64.getUrlDecoder().decode(s.getAuth()),payload.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            } catch (Exception exception) {
                log.warn("Wicket push failed for match {} and subscription {} ({})", matchId,
                        s.getId(), exception.getClass().getSimpleName());
            }
        } catch (Exception exception) {
            log.warn("Wicket push dispatch failed for match {} ({})", matchId,
                    exception.getClass().getSimpleName());
        }
    }
}
