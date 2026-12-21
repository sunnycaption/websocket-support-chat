package com.example.supportchat.controller;

import com.example.supportchat.model.ChatMessage;
import com.example.supportchat.model.ChatMessage.MessageType;
import com.example.supportchat.model.ChatMessage.SenderRole;
import com.example.supportchat.model.ChatRoom;
import com.example.supportchat.service.ChatService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Controller;

import java.util.List;
import java.util.Map;

/**
 * Hai nhóm chức năng:
 *  1. STOMP (@MessageMapping): nhận tin nhắn real-time từ client qua WebSocket.
 *  2. REST (@GetMapping/@PostMapping): tạo phòng, lấy danh sách phòng và lịch sử tin nhắn.
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class ChatController {

    public static final String ADMIN_ROOMS_TOPIC = "/topic/admin/rooms";
    private static final int MAX_CONTENT_LENGTH = 1000;

    private final ChatService chatService;
    private final SimpMessagingTemplate messagingTemplate;

    // ======================= STOMP / WebSocket =======================

    /**
     * Khách hàng báo đã vào phòng: client SEND tới "/app/chat.join".
     * Lưu roomId vào session WebSocket để biết khách nào rời đi khi mất kết nối.
     */
    @MessageMapping("/chat.join")
    public void join(@Payload ChatMessage request, SimpMessageHeaderAccessor headerAccessor) {
        ChatRoom room = chatService.findRoom(request.getRoomId()).orElse(null);
        if (room == null) {
            log.warn("Join vào phòng không tồn tại: {}", request.getRoomId());
            return;
        }
        Map<String, Object> session = headerAccessor.getSessionAttributes();
        session.put("roomId", room.getRoomId());
        session.put("customerName", room.getCustomerName());

        chatService.setOnline(room.getRoomId(), true);
        ChatMessage joinMessage = chatService.saveMessage(ChatMessage.builder()
                .roomId(room.getRoomId())
                .sender(room.getCustomerName())
                .senderRole(SenderRole.CUSTOMER)
                .type(MessageType.JOIN)
                .content(room.getCustomerName() + " đã kết nối")
                .build());
        broadcast(joinMessage);
    }

    /**
     * Gửi tin nhắn: client SEND tới "/app/chat.send".
     * Tin được lưu lịch sử rồi phát tới "/topic/room/{roomId}" và cập nhật "/topic/admin/rooms".
     */
    @MessageMapping("/chat.send")
    public void send(@Payload ChatMessage request, SimpMessageHeaderAccessor headerAccessor) {
        String content = request.getContent() == null ? "" : request.getContent().trim();
        if (content.isEmpty() || content.length() > MAX_CONTENT_LENGTH) {
            return;
        }

        ChatMessage message = ChatMessage.builder().content(content).type(MessageType.CHAT).build();
        Map<String, Object> session = headerAccessor.getSessionAttributes();

        if (session != null && session.get("roomId") != null) {
            // Phiên của khách hàng: lấy roomId/tên từ session phía server,
            // để khách không thể giả mạo gửi tin sang phòng của người khác.
            message.setRoomId((String) session.get("roomId"));
            message.setSender((String) session.get("customerName"));
            message.setSenderRole(SenderRole.CUSTOMER);
        } else {
            // Phiên của nhân viên hỗ trợ (trang /admin)
            // shortcut: trang /admin chưa có đăng nhập; làm thật thì thêm Spring Security và lấy tên từ Principal.
            message.setRoomId(request.getRoomId());
            message.setSender(request.getSender() == null || request.getSender().isBlank()
                    ? "Nhân viên hỗ trợ" : request.getSender().trim());
            message.setSenderRole(SenderRole.AGENT);
        }

        if (chatService.findRoom(message.getRoomId()).isEmpty()) {
            return;
        }
        broadcast(chatService.saveMessage(message));
    }

    /** Phát tin nhắn tới phòng và báo cho trang admin cập nhật danh sách bên trái. */
    private void broadcast(ChatMessage message) {
        messagingTemplate.convertAndSend("/topic/room/" + message.getRoomId(), message);
        chatService.findRoom(message.getRoomId())
                .ifPresent(room -> messagingTemplate.convertAndSend(ADMIN_ROOMS_TOPIC, room));
    }

    // ======================= REST API =======================

    public record CreateRoomRequest(@NotBlank @Size(max = 50) String customerName) {
    }

    /** Khách bấm "Bắt đầu chat": tạo (hoặc lấy lại) phòng riêng của khách. */
    @PostMapping("/api/rooms")
    @ResponseBody
    public ChatRoom createRoom(@Valid @RequestBody CreateRoomRequest request) {
        ChatRoom room = chatService.getOrCreateRoom(request.customerName());
        messagingTemplate.convertAndSend(ADMIN_ROOMS_TOPIC, room);
        return room;
    }

    /** Trang admin tải danh sách khách hàng lúc mở trang. */
    @GetMapping("/api/rooms")
    @ResponseBody
    public List<ChatRoom> getRooms() {
        return chatService.getAllRooms();
    }

    /** Lấy lịch sử tin nhắn cũ khi admin chuyển phòng (hoặc khách tải lại trang). */
    @GetMapping("/api/rooms/{roomId}/messages")
    @ResponseBody
    public List<ChatMessage> getMessages(@PathVariable String roomId) {
        if (chatService.findRoom(roomId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy phòng " + roomId);
        }
        return chatService.getMessages(roomId);
    }
}
