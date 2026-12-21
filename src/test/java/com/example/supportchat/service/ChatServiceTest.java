package com.example.supportchat.service;

import com.example.supportchat.model.ChatMessage;
import com.example.supportchat.model.ChatRoom;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ChatServiceTest {

    private final ChatService service = new ChatService();

    @Test
    void sameCustomerGetsSameRoom_differentCustomersGetDifferentRooms() {
        ChatRoom an = service.getOrCreateRoom("An");
        assertEquals(an.getRoomId(), service.getOrCreateRoom(" an ").getRoomId());
        assertNotEquals(an.getRoomId(), service.getOrCreateRoom("Binh").getRoomId());
        assertEquals(2, service.getAllRooms().size());
    }

    @Test
    void savedMessageIsStoredWithTimestampAndUpdatesRoomPreview() {
        ChatRoom room = service.getOrCreateRoom("An");
        service.saveMessage(ChatMessage.builder()
                .roomId(room.getRoomId()).sender("An")
                .senderRole(ChatMessage.SenderRole.CUSTOMER)
                .type(ChatMessage.MessageType.CHAT).content("Xin chào").build());

        assertEquals(1, service.getMessages(room.getRoomId()).size());
        assertNotNull(service.getMessages(room.getRoomId()).get(0).getTimestamp());
        assertEquals("An: Xin chào", room.getLastMessage());
    }
}
