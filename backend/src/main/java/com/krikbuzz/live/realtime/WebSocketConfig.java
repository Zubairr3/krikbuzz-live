package com.krikbuzz.live.realtime;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * Registers the live feed at {@code /ws}. The path is already open to everyone in SecurityConfig
 * ({@code /ws/**}): the feed is public, read-only match data, and there are no cookies to protect, so
 * any origin may connect.
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final BallWebSocketHandler handler;
    private final BallHandshakeInterceptor interceptor;

    public WebSocketConfig(BallWebSocketHandler handler, BallHandshakeInterceptor interceptor) {
        this.handler = handler;
        this.interceptor = interceptor;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, "/ws")
                .addInterceptors(interceptor)
                .setAllowedOriginPatterns("*");
    }
}