package com.algoforge.config;

import com.algoforge.service.notification.websocket.StompNotificationSecurityInterceptor;
import com.algoforge.service.notification.websocket.WebSocketHandshakeValidationInterceptor;
import com.algoforge.service.notification.websocket.WebSocketNotificationSessionRegistry;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conditional WebSocket/STOMP broker configuration for real-time per-user notifications.
 * Inactive by default unless {@code algoforge.notifications.websocket.enabled=true}.
 */
@Configuration
@EnableWebSocketMessageBroker
@EnableScheduling
@ConditionalOnProperty(
    prefix = "algoforge.notifications.websocket",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = false
)
public class WebSocketNotificationConfig implements WebSocketMessageBrokerConfigurer {

    private final WebSocketNotificationProperties properties;
    private final WebSocketHandshakeValidationInterceptor handshakeInterceptor;
    private final StompNotificationSecurityInterceptor stompSecurityInterceptor;
    private final WebSocketNotificationSessionRegistry sessionRegistry;

    public WebSocketNotificationConfig(
        WebSocketNotificationProperties properties,
        WebSocketHandshakeValidationInterceptor handshakeInterceptor,
        StompNotificationSecurityInterceptor stompSecurityInterceptor,
        WebSocketNotificationSessionRegistry sessionRegistry
    ) {
        this.properties = properties;
        this.handshakeInterceptor = handshakeInterceptor;
        this.stompSecurityInterceptor = stompSecurityInterceptor;
        this.sessionRegistry = sessionRegistry;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        String[] origins = properties.resolvedAllowedOrigins().toArray(String[]::new);
        registry.addEndpoint(properties.getEndpoint())
            .setAllowedOrigins(origins)
            .addInterceptors(handshakeInterceptor);
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        ThreadPoolTaskScheduler heartbeatScheduler = new ThreadPoolTaskScheduler();
        heartbeatScheduler.setPoolSize(2);
        heartbeatScheduler.setThreadNamePrefix("ws-notif-hb-");
        heartbeatScheduler.initialize();

        registry.enableSimpleBroker("/queue")
            .setHeartbeatValue(new long[] {
                properties.effectiveServerHeartbeatMs(),
                properties.effectiveClientHeartbeatMs()
            })
            .setTaskScheduler(heartbeatScheduler);
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.setMessageSizeLimit(properties.effectiveMessageSizeLimitBytes());
        registration.setSendBufferSizeLimit(properties.effectiveSendBufferSizeLimitBytes());
        registration.setSendTimeLimit(properties.effectiveSendTimeLimitMs());
        registration.addDecoratorFactory(delegate -> decorateHandler(delegate));
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(stompSecurityInterceptor);
    }

    @Override
    public boolean configureMessageConverters(List<MessageConverter> messageConverters) {
        JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();
        messageConverters.add(new JacksonJsonMessageConverter(jsonMapper));
        return false;
    }

    @Scheduled(fixedDelayString = "${algoforge.notifications.websocket.stale-cleanup-interval-ms:30000}")
    public void cleanupStaleWebSocketSessions() {
        sessionRegistry.pruneStaleAndExpiredSessions();
    }

    private WebSocketHandler decorateHandler(WebSocketHandler delegate) {
        return new WebSocketHandlerDecorator(delegate) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                sessionRegistry.bindRawSession(session);
                super.afterConnectionEstablished(session);
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session, org.springframework.web.socket.CloseStatus status)
                throws Exception {
                sessionRegistry.unbindRawSession(session.getId());
                sessionRegistry.unregisterSession(session.getId());
                super.afterConnectionClosed(session, status);
            }
        };
    }
}
