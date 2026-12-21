package com.example.supportchat.service;

import com.example.supportchat.model.ChatMessage;
import com.example.supportchat.model.ChatRoom;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Lưu phòng chat và lịch sử tin nhắn trong bộ nhớ (in-memory).
 * ConcurrentHashMap/CopyOnWriteArrayList vì nhiều luồng WebSocket ghi cùng lúc.
 *
 * shortcut: dữ liệu mất khi tắt server; muốn lưu lâu dài thì thay 3 Map dưới đây
 * bằng Spring Data JPA (ChatRoomRepository, ChatMessageRepository) - controller không phải sửa.
 */
@Service
public class ChatService {

    /** roomId -> phòng chat */
    private final Map<String, ChatRoom> rooms = new ConcurrentHashMap<>();

    /** roomId -> danh sách tin nhắn theo thứ tự thời gian */
    private final Map<String, List<ChatMessage>> messages = new ConcurrentHashMap<>();

    /** tên khách (chữ thường) -> roomId, để khách vào lại vẫn thấy lịch sử cũ */
    private final Map<String, String> roomIdByCustomer = new ConcurrentHashMap<>();

    /** Tạo phòng mới cho khách, hoặc trả lại phòng cũ nếu khách đã từng chat. */
    public ChatRoom getOrCreateRoom(String customerName) {
        String name = customerName.trim();
        String roomId = roomIdByCustomer.computeIfAbsent(name.toLowerCase(), key -> {
            String newId = "room-" + UUID.randomUUID().toString().substring(0, 8);
            rooms.put(newId, new ChatRoom(newId, name, false, null, LocalDateTime.now()));
            messages.put(newId, new CopyOnWriteArrayList<>());
            return newId;
        });
        return rooms.get(roomId);
    }

    public Optional<ChatRoom> findRoom(String roomId) {
        return roomId == null ? Optional.empty() : Optional.ofNullable(rooms.get(roomId));
    }

    /** Danh sách phòng, phòng có hoạt động mới nhất lên đầu. */
    public List<ChatRoom> getAllRooms() {
        List<ChatRoom> list = new ArrayList<>(rooms.values());
        list.sort(Comparator.comparing(ChatRoom::getLastActivity).reversed());
        return list;
    }

    public List<ChatMessage> getMessages(String roomId) {
        return List.copyOf(messages.getOrDefault(roomId, List.of()));
    }

    /** Gán thời gian, lưu tin vào lịch sử và cập nhật thông tin xem trước của phòng. */
    public ChatMessage saveMessage(ChatMessage message) {
        message.setTimestamp(LocalDateTime.now());
        messages.get(message.getRoomId()).add(message);

        ChatRoom room = rooms.get(message.getRoomId());
        room.setLastActivity(message.getTimestamp());
        if (message.getType() == ChatMessage.MessageType.CHAT) {
            room.setLastMessage(message.getSender() + ": " + message.getContent());
        }
        return message;
    }

    // shortcut: chỉ lưu true/false; khách mở 2 tab rồi đóng 1 tab sẽ hiện offline, cần thì đếm số kết nối.
    public ChatRoom setOnline(String roomId, boolean online) {
        ChatRoom room = rooms.get(roomId);
        room.setOnline(online);
        return room;
    }
}
