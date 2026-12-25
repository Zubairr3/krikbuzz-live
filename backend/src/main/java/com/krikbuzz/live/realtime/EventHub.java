package com.krikbuzz.live.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Pushes typed events to every fan watching a match on {@code /ws/events}. Chat uses it today; anything
 * else that should reach fans live (AI commentary, leaderboard changes, innings summaries, wicket alerts)
 * calls the same {@link #publish} with its own type.
 *
 * <p>Every frame has the same shape: {@code {"type": "...", "matchId": "...", "data": {...}}}.
 *
 * <p>It works like {@link BallHub}: the event is turned into JSON once, the same text is put on each
 * fan's own bounded queue, and putting it there never blocks. A slow fan can therefore never delay the
 * request that published the event or any other fan; it is closed with 1013 and reconnects.
 */
@Component
public class EventHub {

    private static final Logger log = LoggerFactory.getLogger(EventHub.class);

    /** The JSON frame sent to fans. */
    public record Envelope(String type, String matchId, Object data) {
    }

    private final ConcurrentMap<String, Set<EventSession>> byMatch = new ConcurrentHashMap<>();
    private final ObjectMapper json;

    public EventHub(ObjectMapper json) {
        this.json = json;
    }

    /**
     * Sends an event to every fan connected to the match. Fast and safe to call from anywhere: it never
     * blocks on a fan and never throws, so a problem here can not break the caller's work.
     */
    public void publish(String matchId, String type, Object data) {
        try {
            Set<EventSession> sessions = byMatch.get(matchId);
            if (sessions == null || sessions.isEmpty()) {
                return;
            }
            String frame = json.writeValueAsString(new Envelope(type, matchId, data));
            for (EventSession session : sessions) {
                if (!session.offer(frame)) {
                    log.info("Closing slow fan on match {}: its event queue is full", matchId);
                    session.overload();
                }
            }
        } catch (Exception e) {
            log.warn("Could not publish a {} event: {}", type, e.toString());
        }
    }

    /** How many fans are connected to this match's event socket right now. */
    public int connections(String matchId) {
        Set<EventSession> sessions = byMatch.get(matchId);
        return sessions == null ? 0 : sessions.size();
    }

    /** Atomic with {@link #unregister}, so a fan is never added to a set that is being discarded. */
    void register(EventSession session) {
        byMatch.compute(session.matchId(), (id, set) -> {
            Set<EventSession> sessions = set != null ? set : ConcurrentHashMap.newKeySet();
            sessions.add(session);
            return sessions;
        });
    }

    void unregister(EventSession session) {
        byMatch.computeIfPresent(session.matchId(), (id, set) -> {
            set.remove(session);
            return set.isEmpty() ? null : set;
        });
    }
}