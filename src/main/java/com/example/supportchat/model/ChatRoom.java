package com.example.supportchat.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Phòng chat 1-1 giữa 1 khách hàng và bộ phận hỗ trợ.
 * Đây là dữ liệu hiển thị ở cột bên trái trang /admin.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatRoom {

    private String roomId;

    private String customerName;

    /** Khách có đang kết nối WebSocket hay không */
    private boolean online;

    /** Nội dung tin nhắn gần nhất (để xem trước trong danh sách) */
    private String lastMessage;

    @JsonFormat(pattern = "HH:mm")
    private LocalDateTime lastActivity;
}
