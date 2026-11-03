package com.worksphere.backend.realtime;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import java.util.Arrays;

@Configuration
@EnableWebSocket
public class RealtimeConfig implements WebSocketConfigurer {

    /** Under /api so the existing reverse-proxy rule and the Vite dev proxy already route it. */
    public static final String PATH = "/api/ws";

    private final RealtimeWebSocketHandler handler;
    private final String[] allowedOrigins;

    public RealtimeConfig(RealtimeWebSocketHandler handler,
                          @Value("${worksphere.cors.allowed-origins}") String allowedOrigins) {
        this.handler = handler;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(",")).map(String::trim)
                .filter(s -> !s.isEmpty()).toArray(String[]::new);
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Same origin allow-list as CORS. Authentication happens in the first frame (AUTH), not via cookies.
        registry.addHandler(handler, PATH).setAllowedOrigins(allowedOrigins);
    }
}
