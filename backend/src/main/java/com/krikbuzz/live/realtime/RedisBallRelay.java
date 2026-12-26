package com.krikbuzz.live.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.dto.MatchDtos.BallDto;
import com.krikbuzz.live.match.event.BallAppendedEvent;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;

/** Optional cross-instance delivery. DB remains the replay source; Redis carries only live frames. */
@Component
@ConditionalOnProperty(name = "app.redis.enabled", havingValue = "true")
public class RedisBallRelay implements MessageListener {
    private static final Logger log = LoggerFactory.getLogger(RedisBallRelay.class);
    private static final String CHANNEL = "krikbuzz:balls:v1";
    private static final long WARNING_INTERVAL_NANOS = 30_000_000_000L;
    private final String nodeId = UUID.randomUUID().toString();
    private final AtomicLong lastPublishWarningNanos = new AtomicLong();
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final BallHub hub;

    public RedisBallRelay(StringRedisTemplate redis, ObjectMapper json, BallHub hub,
                          RedisConnectionFactory connectionFactory) {
        this.redis = redis;
        this.json = json;
        this.hub = hub;
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(this, new ChannelTopic(CHANNEL));
        container.afterPropertiesSet();
        container.start();
    }

    @EventListener
    public void publish(BallAppendedEvent event) {
        try {
            redis.convertAndSend(CHANNEL, json.writeValueAsString(new RelayFrame(nodeId, event.ball())));
        } catch (Exception exception) {
            // Redis outage must not stop the local ball feed. Connected remote nodes recover via replay.
            warnPublishFailure(exception);
        }
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            RelayFrame frame = json.readValue(message.getBody(), RelayFrame.class);
            if (!nodeId.equals(frame.nodeId())) hub.broadcast(frame.ball());
        } catch (Exception exception) {
            // Ignore malformed or obsolete messages; REST/DB replay remains authoritative.
            log.debug("Ignoring invalid Redis ball relay message ({})", exception.getClass().getSimpleName());
        }
    }

    private void warnPublishFailure(Exception exception) {
        long now = System.nanoTime();
        long previous = lastPublishWarningNanos.get();
        if ((previous == 0 || now - previous >= WARNING_INTERVAL_NANOS)
                && lastPublishWarningNanos.compareAndSet(previous, now)) {
            log.warn("Redis ball publish failed on node {} ({}); local delivery continues and clients can replay",
                    nodeId, exception.getClass().getSimpleName());
        }
    }

    private record RelayFrame(String nodeId, BallDto ball) { }
}
