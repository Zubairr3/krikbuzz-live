package com.krikbuzz.live.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.service.BallService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * Accepts a fan's connection and hands it to a {@link ClientSession}. The server only talks: anything a
 * fan sends is ignored.
 *
 * <p>Order matters in {@link #afterConnectionEstablished}: the session is registered with the hub
 * (so live balls start queueing for it) before its thread starts reading the database for the replay.
 * See {@link ClientSession} for why that makes the hand-off safe.
 */
@Component
public class BallWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(BallWebSocketHandler.class);
    private static final String CLIENT = "client";

    private final BallHub hub;
    private final BallService ballService;
    private final ObjectMapper json;
    private final int queueCapacity;
    private final long pingSeconds;

    public BallWebSocketHandler(BallHub hub, BallService ballService, ObjectMapper json,
                                @Value("${app.ws.queue-capacity:1000}") int queueCapacity,
                                @Value("${app.ws.ping-seconds:25}") long pingSeconds) {
        this.hub = hub;
        this.ballService = ballService;
        this.json = json;
        this.queueCapacity = queueCapacity;
        this.pingSeconds = pingSeconds;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String matchId = (String) session.getAttributes().get(BallHandshakeInterceptor.MATCH_ID);
        Long since = (Long) session.getAttributes().get(BallHandshakeInterceptor.SINCE);

        // A client that is "ahead" of the server (for example the database was reset) is treated as
        // being caught up to the latest ball we have, so it still receives everything that comes next.
        long startAfter = since == null
                ? ClientSession.LIVE_ONLY
                : Math.min(since, ballService.latest(matchId).map(Ball::getSeq).orElse(0L));

        ClientSession client = new ClientSession(session, matchId, startAfter, ballService, json,
                queueCapacity, pingSeconds);
        session.getAttributes().put(CLIENT, client);
        hub.register(client);                                           // 1. start queueing live balls
        Thread.ofVirtual().name("ws-" + session.getId()).start(client); // 2. replay, then go live
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        // The feed is one-way; fans have nothing to tell us.
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("WebSocket transport error on {}: {}", session.getId(), exception.toString());
        cleanup(session);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        cleanup(session);
    }

    private void cleanup(WebSocketSession session) {
        if (session.getAttributes().get(CLIENT) instanceof ClientSession client) {
            hub.unregister(client);
            client.stop();
        }
    }
}