package com.example.supportchat.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Một tin nhắn trong phòng chat (cũng là payload JSON gửi qua STOMP).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatMessage {

    /** Phòng chat riêng của 1 khách hàng */
    private String roomId;

    /** Tên người gửi (tên khách hoặc tên nhân viên) */
    private String sender;

    private SenderRole senderRole;

    private String content;

    private MessageType type;

    /** Server tự gán khi nhận tin; trả về client dạng "HH:mm" */
    @JsonFormat(pattern = "HH:mm")
    private LocalDateTime timestamp;

    public enum SenderRole {
        CUSTOMER, AGENT
    }

    public enum MessageType {
        CHAT,   // tin nhắn thường
        JOIN,   // khách vừa kết nối
        LEAVE   // khách vừa rời đi
    }
}
