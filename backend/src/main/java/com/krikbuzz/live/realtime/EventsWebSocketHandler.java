package com.krikbuzz.live.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * Accepts a fan's connection to {@code /ws/events?matchId=<id>} and hands it to an {@link EventSession}.
 * The handshake (missing matchId: 400, unknown match: 404) is checked by the same
 * {@link BallHandshakeInterceptor} as the ball feed. The server only talks: anything a fan sends is ignored.
 */
@Component
public class EventsWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(EventsWebSocketHandler.class);
    private static final String SESSION = "event-session";

    private final EventHub hub;
    private final int queueCapacity;
    private final long pingSeconds;

    public EventsWebSocketHandler(EventHub hub,
                                  @Value("${app.ws.queue-capacity:1000}") int queueCapacity,
                                  @Value("${app.ws.ping-seconds:25}") long pingSeconds) {
        this.hub = hub;
        this.queueCapacity = queueCapacity;
        this.pingSeconds = pingSeconds;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String matchId = (String) session.getAttributes().get(BallHandshakeInterceptor.MATCH_ID);
        EventSession fan = new EventSession(session, matchId, queueCapacity, pingSeconds);
        session.getAttributes().put(SESSION, fan);
        hub.register(fan);                                             // 1. start queueing events
        Thread.ofVirtual().name("events-" + session.getId()).start(fan); // 2. send them
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // One-way socket; fans have nothing to tell us (they send chat over HTTP).
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("Event socket transport error on {}: {}", session.getId(), exception.toString());
        cleanup(session);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        cleanup(session);
    }

    private void cleanup(WebSocketSession session) {
        if (session.getAttributes().get(SESSION) instanceof EventSession fan) {
            hub.unregister(fan);
            fan.stop();
        }
    }
}