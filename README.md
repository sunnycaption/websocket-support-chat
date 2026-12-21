# 💬 Chat hỗ trợ khách hàng với WebSocket + Spring Boot

Bài tập môn **Lập trình Web**: *Tìm hiểu cơ chế hoạt động của WebSocket và vận dụng WebSocket + Spring Boot xây dựng chức năng chat hỗ trợ khách hàng.*

Mô hình: **Khách hàng ↔ Nhân viên hỗ trợ (1-1, mỗi khách một phòng chat riêng)**.

| Công nghệ | Phiên bản / ghi chú |
|---|---|
| Java | 17+ |
| Spring Boot | 3.3.x (Web, WebSocket, Thymeleaf, Validation) |
| Giao thức | WebSocket + STOMP, dự phòng bằng SockJS |
| Frontend | HTML5, Bootstrap 5, `sockjs-client`, `stomp.js` |
| Lưu trữ | In-memory (`ConcurrentHashMap`) – không cần database |
| Cổng | `8080` |

---

## PHẦN 1. LÝ THUYẾT WEBSOCKET

### 1.1. WebSocket là gì?

**WebSocket** (chuẩn [RFC 6455](https://datatracker.ietf.org/doc/html/rfc6455)) là giao thức truyền thông **hai chiều (full-duplex)** trên **một kết nối TCP duy nhất, tồn tại lâu dài** giữa client và server.
Sau khi kết nối được thiết lập, **cả hai phía đều có thể chủ động gửi dữ liệu bất cứ lúc nào** mà không cần bên kia "hỏi" trước.

- URL dùng scheme `ws://` (không mã hóa) hoặc `wss://` (mã hóa TLS, giống `https://`).
- Dùng chung cổng 80/443 với HTTP nên dễ đi qua tường lửa, proxy.
- Phù hợp cho ứng dụng **thời gian thực**: chat, thông báo, game online, bảng giá chứng khoán, dashboard theo dõi...

### 1.2. So sánh HTTP và WebSocket

| Tiêu chí | HTTP (request/response) | WebSocket |
|---|---|---|
| Chiều giao tiếp | Một chiều: client hỏi → server trả lời | Hai chiều (full-duplex) |
| Kết nối | Mỗi request một vòng hỏi-đáp (keep-alive vẫn phải gửi request) | Một kết nối mở suốt phiên làm việc |
| Server chủ động gửi? | ❌ Không (phải dùng polling / long-polling / SSE) | ✅ Có, đẩy (push) ngay lập tức |
| Overhead mỗi lần gửi | Lớn: header HTTP (cookie, user-agent...) hàng trăm byte | Nhỏ: header frame chỉ 2–14 byte |
| Độ trễ | Cao hơn (thiết lập request mới) | Rất thấp |
| Trạng thái | Stateless | Stateful (server giữ kết nối) |
| Phù hợp | Tải trang, REST API, CRUD | Chat, real-time, thông báo đẩy |

**Trước khi có WebSocket**, muốn "real-time" phải dùng:
- *Polling*: cứ vài giây client gọi API hỏi "có tin mới không?" → tốn tài nguyên, trễ.
- *Long-polling*: server giữ request đến khi có dữ liệu mới trả lời → vẫn tốn một request cho mỗi tin.

### 1.3. Cơ chế bắt tay (Handshake) – HTTP Upgrade → `101 Switching Protocols`

WebSocket **bắt đầu bằng một request HTTP bình thường**, sau đó "nâng cấp" (upgrade) kết nối:

**Bước 1 – Client gửi HTTP GET kèm yêu cầu nâng cấp:**

```http
GET /ws/123/abcd/websocket HTTP/1.1
Host: localhost:8080
Upgrade: websocket
Connection: Upgrade
Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==
Sec-WebSocket-Version: 13
Sec-WebSocket-Protocol: v12.stomp, v11.stomp, v10.stomp
Origin: http://localhost:8080
```

**Bước 2 – Server đồng ý, trả về mã `101 Switching Protocols`:**

```http
HTTP/1.1 101 Switching Protocols
Upgrade: websocket
Connection: Upgrade
Sec-WebSocket-Accept: s3pPLMBiTxaQ9kYGzzhZRbK+xOo=
Sec-WebSocket-Protocol: v12.stomp
```

- `Sec-WebSocket-Accept` = `Base64( SHA-1( Sec-WebSocket-Key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11" ) )`. Client kiểm tra giá trị này để chắc chắn server thật sự hiểu WebSocket.
- `Sec-WebSocket-Protocol`: chọn **sub-protocol** chạy bên trên (ở đây là STOMP).

**Bước 3 – Truyền dữ liệu bằng frame:** từ đây kết nối TCP không còn nói HTTP nữa; hai bên trao đổi các **frame** WebSocket (text, binary, ping/pong để giữ kết nối, close để đóng).

**Bước 4 – Đóng kết nối:** một bên gửi frame `close`, bên kia trả `close`, rồi đóng TCP.

```
Client                                       Server
  |  ---- HTTP GET + Upgrade: websocket ---->  |
  |  <--- HTTP 101 Switching Protocols ------  |
  |  ========= kết nối WebSocket mở ========== |
  |  ---- frame: SEND tin nhắn ------------->  |
  |  <--- frame: MESSAGE (server tự đẩy) ----  |
  |  <--- frame: MESSAGE --------------------  |
  |  ---- frame: close ---------------------->  |
```

> 👉 Có thể tự xem: mở **DevTools → Network → lọc "WS"** khi chạy dự án, bấm vào request `websocket` sẽ thấy status `101` và tab **Messages** chứa các frame STOMP.

### 1.4. STOMP là gì và tại sao cần?

WebSocket chỉ là "đường ống" truyền byte/text – **không quy định định dạng tin nhắn, không có khái niệm "phòng", "kênh", "người nhận"**.
**STOMP** (Simple Text Oriented Messaging Protocol) là giao thức nhắn tin dạng text chạy **bên trên** WebSocket, cung cấp mô hình **publish/subscribe**:

| Frame STOMP | Ý nghĩa |
|---|---|
| `CONNECT` / `CONNECTED` | Mở phiên STOMP |
| `SUBSCRIBE destination:/topic/room/abc` | Đăng ký nhận tin từ một kênh |
| `SEND destination:/app/chat.send` | Gửi tin lên server |
| `MESSAGE` | Server đẩy tin xuống các client đã subscribe |
| `DISCONNECT` | Kết thúc phiên |

Ví dụ một frame `SEND`:

```
SEND
destination:/app/chat.send
content-type:application/json

{"roomId":"room-1a2b3c4d","content":"Xin chào"}^@
```

**Cách Spring Boot xử lý STOMP** (cấu hình trong `WebSocketConfig.java`):

```
                 /app/chat.send                          /topic/room/{roomId}
Client ──SEND──────────────────► @MessageMapping ──────────────────► Simple Broker ──MESSAGE──► các client đã SUBSCRIBE
                                 (ChatController)   SimpMessagingTemplate   (in-memory)
```

- `setApplicationDestinationPrefixes("/app")`: tin gửi tới `/app/**` được chuyển vào các hàm `@MessageMapping` trong controller (giống `@RequestMapping` của REST).
- `enableSimpleBroker("/topic")`: broker trong bộ nhớ giữ danh sách subscriber và phát tin tới mọi client đang subscribe `/topic/**`.
- `SimpMessagingTemplate.convertAndSend(destination, object)`: từ code Java, chủ động đẩy tin (đối tượng được chuyển sang JSON) tới một destination.

### 1.5. SockJS là gì?

Một số môi trường không dùng được WebSocket (trình duyệt cũ, proxy công ty chặn `Upgrade`...). **SockJS** là thư viện **giả lập API WebSocket**:
- Ưu tiên dùng WebSocket thật.
- Nếu không được, tự động **fallback** sang `xhr-streaming`, `xhr-polling`, `eventsource`... mà code ứng dụng không phải thay đổi.
- Phía server chỉ cần `registry.addEndpoint("/ws").withSockJS()`. Khi kết nối, client gọi `GET /ws/info` trước để biết server hỗ trợ những phương thức nào, rồi mới mở `/ws/{server-id}/{session-id}/websocket`.

### 1.6. Ưu điểm và nhược điểm của WebSocket

**Ưu điểm**
- Real-time thực sự, độ trễ thấp; server chủ động đẩy dữ liệu.
- Tiết kiệm băng thông: chỉ bắt tay một lần, frame sau đó rất nhỏ.
- Hai chiều trên cùng một kết nối, chạy qua cổng 80/443 quen thuộc.
- Được mọi trình duyệt hiện đại hỗ trợ; Spring có sẵn STOMP + broker.

**Nhược điểm**
- Server phải giữ nhiều kết nối mở → tốn bộ nhớ, khó mở rộng ngang (nhiều server cần broker ngoài như RabbitMQ/ActiveMQ/Redis để chia sẻ tin).
- Không có sẵn cơ chế cache, retry, định dạng như HTTP → phải dùng thêm giao thức con (STOMP).
- Phải tự xử lý mất kết nối và kết nối lại.
- Một số proxy/firewall cũ chặn → cần SockJS dự phòng.
- Bảo mật cần chú ý: kiểm tra `Origin`, xác thực người dùng khi CONNECT, dùng `wss://`.

---

## PHẦN 2. HƯỚNG DẪN CHẠY & KIỂM THỬ DỰ ÁN

### 2.1. Cấu trúc thư mục

```
support-chat/
├── pom.xml
├── README.md
├── .gitignore
└── src/
    ├── main/
    │   ├── java/com/example/supportchat/
    │   │   ├── SupportChatApplication.java      # Hàm main
    │   │   ├── config/
    │   │   │   └── WebSocketConfig.java         # Endpoint /ws (SockJS), broker /topic, prefix /app
    │   │   ├── controller/
    │   │   │   ├── ChatController.java          # @MessageMapping + REST API
    │   │   │   └── ViewController.java          # /, /customer, /admin
    │   │   ├── listener/
    │   │   │   └── WebSocketEventListener.java  # Bắt sự kiện connect/disconnect
    │   │   ├── model/
    │   │   │   ├── ChatMessage.java             # Tin nhắn (roomId, sender, senderRole, content, type, timestamp)
    │   │   │   └── ChatRoom.java                # Phòng chat của 1 khách
    │   │   └── service/
    │   │       └── ChatService.java             # Lưu phòng + lịch sử in-memory
    │   └── resources/
    │       ├── application.properties           # server.port=8080
    │       ├── static/css/chat.css
    │       └── templates/
    │           ├── index.html                   # Chọn vai trò
    │           ├── customer.html                # Giao diện khách hàng
    │           └── admin.html                   # Giao diện nhân viên (2 cột)
    └── test/java/com/example/supportchat/service/
        └── ChatServiceTest.java
```

### 2.2. Thiết kế kênh (destination) STOMP

| Destination | Chiều | Ai dùng | Mục đích |
|---|---|---|---|
| `/app/chat.join` | Client → Server | Khách | Báo đã vào phòng → server gửi thông báo `JOIN` |
| `/app/chat.send` | Client → Server | Khách, Nhân viên | Gửi tin nhắn |
| `/topic/room/{roomId}` | Server → Client | Khách (phòng mình), Nhân viên (phòng đang mở) | Tin nhắn của 1 phòng |
| `/topic/admin/rooms` | Server → Client | Nhân viên | Cập nhật danh sách khách (khách mới, tin mới, online/offline) |

REST API:

| Method | URL | Mục đích |
|---|---|---|
| `POST` | `/api/rooms` body `{"customerName":"An"}` | Tạo phòng riêng (khách cũ cùng tên thì lấy lại phòng cũ) |
| `GET` | `/api/rooms` | Danh sách phòng cho trang admin |
| `GET` | `/api/rooms/{roomId}/messages` | Lịch sử tin nhắn khi admin chuyển phòng |

**Luồng hoạt động:**
1. Khách nhập tên → `POST /api/rooms` → nhận `roomId` riêng → kết nối `/ws` → `SUBSCRIBE /topic/room/{roomId}` → `SEND /app/chat.join`.
2. Server lưu `roomId` vào session WebSocket, đánh dấu online, phát thông báo JOIN tới phòng và cập nhật `/topic/admin/rooms` → danh sách bên trái của admin tự hiện khách mới.
3. Khách gửi tin → `/app/chat.send` → server lấy `roomId` **từ session** (khách không thể gửi sang phòng người khác) → lưu lịch sử → phát tới `/topic/room/{roomId}`.
4. Admin bấm tên khách → `GET /api/rooms/{roomId}/messages` lấy lịch sử → `SUBSCRIBE /topic/room/{roomId}` → trả lời qua `/app/chat.send`.
5. Khách đóng tab → Spring phát `SessionDisconnectEvent` → `WebSocketEventListener` đánh dấu offline và gửi thông báo `LEAVE`.

### 2.3. Yêu cầu

- **JDK 17** trở lên (`java -version`)
- **Maven 3.8+** (`mvn -v`) – hoặc mở bằng IntelliJ IDEA / VS Code / Eclipse là tự có
- Có mạng Internet (trang HTML tải Bootstrap, SockJS, stomp.js từ CDN)

### 2.4. Chạy dự án

```bash
git clone <link-repo-github-cua-ban>
cd <ten-thu-muc-repo>
mvn spring-boot:run
```

Hoặc trong IntelliJ: mở `SupportChatApplication.java` → bấm ▶ Run.

Khi console hiện `Tomcat started on port 8080`, mở trình duyệt: **http://localhost:8080**

Chạy unit test: `mvn test`

### 2.5. Kiểm thử chat song song (2 tab)

1. **Tab 1** – mở `http://localhost:8080/admin` (Nhân viên hỗ trợ). Góc phải hiện **"Đã kết nối"**.
2. **Tab 2** – mở `http://localhost:8080/customer`, nhập tên `Nguyễn Văn A`, bấm **Bắt đầu chat**.
   - ✅ Tab admin: cột trái **tự xuất hiện** "Nguyễn Văn A" với chấm xanh (online), không cần F5.
3. Ở tab khách, gửi: `Chào shop, đơn hàng của tôi chưa giao`.
   - ✅ Tab admin: khách hiện badge đỏ số tin mới và dòng xem trước nội dung.
4. Ở tab admin, **bấm vào "Nguyễn Văn A"** → thấy lịch sử (thông báo "đã kết nối" + tin nhắn, có giờ `HH:mm`). Trả lời: `Dạ shop kiểm tra ngay ạ`.
   - ✅ Tab khách nhận tin ngay lập tức.
5. **Tab 3** (nên dùng cửa sổ ẩn danh hoặc trình duyệt khác) – mở `/customer`, nhập tên `Trần Thị B`, gửi tin.
   - ✅ Admin thấy 2 khách riêng biệt; bấm qua lại giữa 2 khách thì lịch sử đổi đúng phòng.
   - ✅ Khách A **không** thấy tin của khách B (mỗi khách một `roomId`).
6. **Đóng tab** của khách A.
   - ✅ Admin: chấm của A chuyển xám, trong khung chat xuất hiện "Nguyễn Văn A đã rời cuộc trò chuyện".
7. Mở lại `/customer`, nhập lại đúng tên `Nguyễn Văn A` → khách vào lại **phòng cũ** và thấy lại lịch sử.

> Xem frame thật: DevTools (F12) → Network → lọc **WS** → chọn request `websocket` → tab **Messages**.

### 2.6. Giới hạn & hướng mở rộng

- Dữ liệu lưu trong RAM → **mất khi tắt server**. Mở rộng: thêm Spring Data JPA + MySQL/PostgreSQL, chỉ cần thay phần lưu trữ trong `ChatService`.
- Trang `/admin` chưa có đăng nhập. Mở rộng: Spring Security, lấy tên nhân viên từ `Principal`.
- Simple Broker chỉ chạy trên 1 server. Mở rộng nhiều server: `enableStompBrokerRelay()` với RabbitMQ/ActiveMQ.
