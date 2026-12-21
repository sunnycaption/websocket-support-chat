package com.example.supportchat.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * Cấu hình WebSocket dùng giao thức STOMP.
 *
 * Luồng đi của một tin nhắn:
 *   Client --SEND /app/chat.send--> @MessageMapping("/chat.send") trong ChatController
 *   ChatController --convertAndSend("/topic/room/{roomId}")--> Simple Broker
 *   Simple Broker --MESSAGE--> mọi client đang SUBSCRIBE "/topic/room/{roomId}"
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Endpoint để client thực hiện HTTP Handshake (Upgrade: websocket).
        // withSockJS(): nếu trình duyệt/mạng không hỗ trợ WebSocket, SockJS tự chuyển sang
        // các phương án dự phòng (xhr-streaming, long-polling...).
        registry.addEndpoint("/ws").withSockJS();
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // Broker trong bộ nhớ: phát tin đến các destination bắt đầu bằng /topic
        registry.enableSimpleBroker("/topic");
        // Tin client gửi tới /app/** sẽ được định tuyến vào các hàm @MessageMapping
        registry.setApplicationDestinationPrefixes("/app");
    }
}
