package com.krikbuzz.live.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.event.BallAppendedEvent;
import com.krikbuzz.live.match.dto.MatchDtos.BallDto;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;


import com.krikbuzz.live.match.dto.MatchDtos;
import com.krikbuzz.live.match.service.BallService;
/**
 * Fans every new ball out to every connected fan of that match.
 *
 * <p>It keeps a set of {@link ClientSession}s per match. When a ball is stored it is serialized to JSON
 * once, and the same text is put on each fan's queue. Putting it on a queue never blocks, so one slow
 * fan can never delay the others or the simulator that is producing balls.
 */
@Component
public class BallHub {

    private static final Logger log = LoggerFactory.getLogger(BallHub.class);

    private final ConcurrentMap<String, Set<ClientSession>> byMatch = new ConcurrentHashMap<>();
    private final ObjectMapper json;

    public BallHub(ObjectMapper json) {
        this.json = json;
    }

    /** Start sending balls to this fan. Atomic with {@link #unregister}, so a fan is never added to a set that is being discarded. */
    void register(ClientSession client) {
        byMatch.compute(client.matchId(), (id, set) -> {
            Set<ClientSession> sessions = set != null ? set : ConcurrentHashMap.newKeySet();
            sessions.add(client);
            return sessions;
        });
    }

    void unregister(ClientSession client) {
        byMatch.computeIfPresent(client.matchId(), (id, set) -> {
            set.remove(client);
            return set.isEmpty() ? null : set;
        });
    }

    /** How many fans are connected to this match right now. */
    public int connections(String matchId) {
        Set<ClientSession> sessions = byMatch.get(matchId);
        return sessions == null ? 0 : sessions.size();
    }

    /**
     * Runs on the thread that stored the ball, inside {@code BallService}'s lock, so it must be fast and
     * must never throw: an exception here would break ball production.
     */
    @EventListener
    public void onBallAppended(BallAppendedEvent event) {
        broadcast(event.ball());
    }

    /** Deliver a ball received from Redis to this node's clients. */
    public void broadcast(BallDto ball) {
        try {
            Set<ClientSession> sessions = byMatch.get(ball.matchId());
            if (sessions == null || sessions.isEmpty()) {
                return;
            }
            ClientSession.Frame frame = new ClientSession.Frame(ball.seq(), json.writeValueAsString(ball));
            for (ClientSession session : sessions) {
                if (!session.offer(frame)) {
                    log.info("Closing slow fan on match {}: its queue is full", ball.matchId());
                    session.overload();
                }
            }
        } catch (Exception e) {
            log.warn("Could not fan out a ball: {}", e.toString());
        }
    }
}
