package com.example.supportchat.listener;

import com.example.supportchat.controller.ChatController;
import com.example.supportchat.model.ChatMessage;
import com.example.supportchat.model.ChatMessage.MessageType;
import com.example.supportchat.model.ChatMessage.SenderRole;
import com.example.supportchat.model.ChatRoom;
import com.example.supportchat.service.ChatService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.util.Map;

/**
 * Lắng nghe vòng đời kết nối WebSocket.
 * Khi khách đóng tab / mất mạng, Spring phát SessionDisconnectEvent:
 * ta đánh dấu khách offline và gửi thông báo LEAVE vào phòng.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebSocketEventListener {

    private final ChatService chatService;
    private final SimpMessagingTemplate messagingTemplate;

    @EventListener
    public void handleConnected(SessionConnectedEvent event) {
        log.info("Có kết nối WebSocket mới, sessionId={}", StompHeaderAccessor.wrap(event.getMessage()).getSessionId());
    }

    @EventListener
    public void handleDisconnect(SessionDisconnectEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        Map<String, Object> session = accessor.getSessionAttributes();
        String roomId = session == null ? null : (String) session.get("roomId");
        log.info("Ngắt kết nối WebSocket, sessionId={}, roomId={}", event.getSessionId(), roomId);

        // Chỉ phiên của khách hàng mới có roomId (đã gọi /app/chat.join); phiên admin bỏ qua.
        if (roomId == null || chatService.findRoom(roomId).isEmpty()) {
            return;
        }
        String customerName = (String) session.get("customerName");
        ChatRoom room = chatService.setOnline(roomId, false);
        ChatMessage leaveMessage = chatService.saveMessage(ChatMessage.builder()
                .roomId(roomId)
                .sender(customerName)
                .senderRole(SenderRole.CUSTOMER)
                .type(MessageType.LEAVE)
                .content(customerName + " đã rời cuộc trò chuyện")
                .build());

        messagingTemplate.convertAndSend("/topic/room/" + roomId, leaveMessage);
        messagingTemplate.convertAndSend(ChatController.ADMIN_ROOMS_TOPIC, room);
    }
}
