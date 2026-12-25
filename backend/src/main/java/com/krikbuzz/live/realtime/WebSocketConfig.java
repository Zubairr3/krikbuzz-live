package com.krikbuzz.live.realtime;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * Registers the two WebSocket endpoints:
 * <ul>
 *   <li>{@code /ws}: the live ball feed (unchanged since Day 3). Only {@code "ball"} messages.</li>
 *   <li>{@code /ws/events}: typed events such as chat, pushed through {@link EventHub}.</li>
 * </ul>
 * Both paths are already open to everyone in SecurityConfig ({@code /ws/**}): they carry public,
 * read-only match data, and there are no cookies to protect, so any origin may connect.
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final BallWebSocketHandler handler;
    private final EventsWebSocketHandler eventsHandler;
    private final BallHandshakeInterceptor interceptor;

    public WebSocketConfig(BallWebSocketHandler handler, EventsWebSocketHandler eventsHandler,
                           BallHandshakeInterceptor interceptor) {
        this.handler = handler;
        this.eventsHandler = eventsHandler;
        this.interceptor = interceptor;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws")
                .addInterceptors(interceptor)
                .setAllowedOriginPatterns("*");
        registry.addHandler(eventsHandler, "/ws/events")
                .addInterceptors(interceptor)
                .setAllowedOriginPatterns("*");
    }
}