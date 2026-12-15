# Website Quiz nhiều người chơi

Bài tập lớn học phần Lập trình mạng. Chủ phòng chọn bộ đề và mời người chơi bằng mã, liên kết hoặc QR. Mỗi người trả lời theo tiến độ riêng. Máy chủ kiểm tra thời hạn, chấm điểm và cập nhật bảng xếp hạng theo thời gian thực.

**Frontend chạy trực tiếp tại [http://localhost:5173](http://localhost:5173).** Cloudflare Tunnel cũng trỏ đến cổng `5173`. Vite chuyển tiếp cả API và WebSocket tới Spring Boot, nên chỉ cần một địa chỉ để mở giao diện và tham gia trận.

## Thông tin nhóm

| STT | Họ và Tên | MSSV | Email | Đóng góp |
|-----|-----------|------|-------|----------|
| 1 | Đỗ Văn Quang Huy | B23DCCN382 | qhwy1403@gmail.com | Bộ đề, câu hỏi và lịch sử trận, chat ở phòng chờ |
| 2 | Đặng Kỳ Vĩ | B23DCCN914 | 29112005vi@gmail.com | Quản lý phòng, thành viên và kết nối, thiết kế database, đăng ký/đăng nhập tài khoản |
| 3 | Nguyễn Văn An | B23DCCN004 | nguyenan8205@gmail.com | Lượt chơi, thời hạn và chấm điểm, tạo QR |

**Tên nhóm:** Nhóm 05 – Lập trình mạng

**Chủ đề đã đăng ký:** Website Quiz

## Chạy dự án

Các lệnh dưới đây chạy từ thư mục gốc của dự án. Cần Node.js 18 hoặc từ 20 trở lên, npm và một trong hai môi trường chạy backend bên dưới.

### 1. Chuẩn bị cấu hình

```bash
git clone https://github.com/nguyenan-ptit/Web-quiz.git
cd Web-quiz
```

Nếu chưa có `.env`, sao chép [`.env.example`](.env.example) thành `.env` ở thư mục gốc. Giữ thông tin MySQL của máy đang dùng và không đưa mật khẩu vào Git.

```dotenv
SERVER_PORT=8080
BACKEND_URL=http://localhost:8080
QUIZ_ORIGINS=http://localhost:5173
VITE_PUBLIC_URL=
```

### 2. Khởi động MySQL và Spring Boot

**Dùng Docker Compose** nếu đã cài Docker. Compose chạy MySQL và backend. Frontend chạy riêng ở bước 3.

```bash
docker compose up -d --build
docker compose logs -f server
```

**Chạy trực tiếp** nếu máy đã có JDK 17 trở lên, Maven và MySQL 8.0. Tạo cơ sở dữ liệu trong MySQL nếu chưa có.

```sql
CREATE DATABASE IF NOT EXISTS quiz_app CHARACTER SET utf8mb4;
```

Kiểm tra `DB_URL`, `DB_USER` và `DB_PASSWORD` trong `.env`. Tài khoản MySQL cần quyền tạo và cập nhật bảng trong cơ sở dữ liệu đã chọn. Chạy lệnh sau từ thư mục gốc.

```bash
mvn -f source/server/pom.xml spring-boot:run
```

Khi backend khởi động, Flyway áp dụng các [migration](source/server/src/main/resources/db/migration/) còn thiếu. Đợi dòng `Started QuizApplication` trước khi đăng nhập.

### 3. Chạy frontend trên cổng 5173

Mở cửa sổ lệnh thứ hai ở thư mục gốc.

```bash
cd source/client
npm ci
npm run dev -- --strictPort
```

Mở [http://localhost:5173](http://localhost:5173). Giữ Vite chạy trong suốt buổi demo. Chỉ cần chạy lại `npm ci` khi cài lần đầu hoặc khi các phụ thuộc thay đổi. Nếu cổng đang bận, `--strictPort` giúp phát hiện ngay để tránh lệch cổng với tunnel.

### 4. Demo qua Cloudflare Tunnel

Nếu chỉ dùng trên máy cá nhân, có thể bỏ qua bước này. Để mời người chơi qua điện thoại, giữ nguyên tiến trình Vite ở bước 3 và cấu hình tuyến sau trên máy chạy tunnel.

| Thành phần | Giá trị |
|---|---|
| Tên miền | `quiz.testdemo.id.vn` |
| Dịch vụ đích của tunnel | `http://127.0.0.1:5173` |
| Địa chỉ gửi cho người chơi | [https://quiz.testdemo.id.vn](https://quiz.testdemo.id.vn) |

Cập nhật hai dòng trong `.env` ở thư mục gốc.

```dotenv
QUIZ_ORIGINS=http://localhost:5173,https://quiz.testdemo.id.vn
VITE_PUBLIC_URL=https://quiz.testdemo.id.vn
```

- `QUIZ_ORIGINS` liệt kê các địa chỉ được phép mở WebSocket. Phân cách bằng dấu phẩy, không thêm khoảng trắng hoặc dấu `/` cuối địa chỉ.
- `VITE_PUBLIC_URL` quyết định địa chỉ trong mã QR và liên kết mời. Khi để trống, ứng dụng dùng địa chỉ trang đang mở. Nếu chủ phòng mở bằng `localhost`, điện thoại quét QR sẽ trỏ về chính điện thoại.
- [Cấu hình Vite](source/client/vite.config.ts) đã cho phép `quiz.testdemo.id.vn` trong `server.allowedHosts`. Nếu đổi tên miền, cập nhật cả cấu hình này và hai biến trên.

Sau khi đổi cấu hình, khởi động lại Vite và backend. Với Compose, chạy `docker compose up -d server` từ thư mục gốc để áp dụng biến môi trường mới. Giữ MySQL, Spring Boot, Vite và tunnel hoạt động khi demo.


## Thử một trận trên hai trình duyệt

1. Đăng ký tài khoản ở trình duyệt thứ nhất. Tạo bộ đề và thêm câu hỏi hoặc nhập [tệp CSV mẫu](docs/import-samples/questions_valid.csv).
2. Tạo phòng, chọn bộ đề, đặt thời gian và nhấn **Lưu cấu hình**. Với **Theo đề**, câu chưa đặt thời lượng dùng thời gian phòng. Với **Theo cấu hình phòng**, mọi câu dùng chung giới hạn từ 5 đến 300 giây.
3. Mở cửa sổ ẩn danh hoặc dùng điện thoại. Vào với tư cách khách, nhập mã phòng hoặc quét QR. Kiểm tra danh sách thành viên và gửi thử một tin nhắn.
4. Chủ phòng chọn **Chỉ theo dõi bảng xếp hạng** hoặc **Tham gia trả lời câu hỏi**, rồi nhấn **Bắt đầu trận**. Nếu chỉ có một mình, chọn tham gia để tự thử bộ đề.
5. Trả lời một câu rồi tải lại trang giữa câu tiếp theo. Kiểm tra thời gian còn lại và bảng điểm. Khi trận kết thúc, chọn **Xem lại từng câu** để đối chiếu kết quả.

## Kiến trúc và công nghệ

```text
Trình duyệt ── localhost:5173 hoặc HTTPS qua Cloudflare Tunnel
    └── Vite :5173
        ├── /api/*  (HTTP) ──────┐
        └── /ws     (WebSocket) ─┴── Spring Boot :8080 ── JDBC ── MySQL :3306
```

| Thành phần | Công nghệ và nhiệm vụ |
|---|---|
| Frontend | React 18, TypeScript, Vite 5, React Router, Zustand, TanStack Query và qrcode |
| Backend | Java 17, Spring Boot 3.3.5, Spring Web, WebSocket, Security, Validation và JDBC |
| Dữ liệu | MySQL 8.0 và Flyway lưu tài khoản, bộ đề, phòng, lượt trả lời và kết quả |
| Kiểm thử | JUnit 5, Spring Boot Test và Mockito |

Khi bắt đầu trận, máy chủ sao chép câu hỏi, đáp án và thời lượng áp dụng cho từng câu. Mỗi người có lượt và hạn nộp riêng. Trả lời đúng trước hạn được tính theo phần nguyên của `điểm tối đa × thời gian còn lại / thời lượng câu`, tối thiểu 1 điểm. Nếu bật thưởng chuỗi, từ câu đúng liên tiếp thứ hai, mức thưởng tăng 10 điểm mỗi bước, tối đa 50 điểm. Trả lời sai hoặc hết giờ được 0 điểm.

## Giao thức

### HTTP REST

Frontend gọi các đường dẫn tương đối dưới `/api`. Các yêu cầu cần xác thực gửi tiêu đề `Authorization: Bearer <token>`.

| Endpoint | Method | Mô tả |
|----------|--------|-------|
| `/api/auth/register` | POST | Đăng ký `{username, email, displayName, password}` |
| `/api/auth/login` | POST | Đăng nhập `{username, password}`, trả về token phiên |
| `/api/auth/guest` | POST | Tạo phiên khách `{displayName}` |
| `/api/auth/me` | GET | Thông tin người dùng hiện tại |
| `/api/auth/logout` | POST | Đăng xuất |
| `/api/quiz-sets` | GET / POST | Danh sách / tạo bộ đề |
| `/api/quiz-sets/{id}` | PUT / DELETE | Sửa / xóa bộ đề |
| `/api/quiz-sets/{id}/questions` | GET / POST | Danh sách / thêm câu hỏi |
| `/api/questions/{id}` | PUT / DELETE | Sửa / xóa câu hỏi |
| `/api/questions/{id}/move` | PATCH | Đổi thứ tự câu hỏi |
| `/api/quiz-sets/{id}/import` | POST | Nhập câu hỏi từ CSV |
| `/api/quiz-sets/{id}/copy` | POST | Sao chép bộ đề |
| `/api/quiz-sets/{id}/share` | POST / DELETE | Bật / tắt liên kết chia sẻ |
| `/api/shared/{code}` | GET | Xem bộ đề được chia sẻ |
| `/api/shared/{code}/copy` | POST | Sao chép bộ đề được chia sẻ về tài khoản |
| `/api/quiz-sets/{id}/stats` | GET | Thống kê kết quả theo câu hỏi |
| `/api/games` | GET | Lịch sử đã chơi (`role=player`) hoặc đã tổ chức (`role=host`) |
| `/api/games/{id}` | GET | Chi tiết một trận |
| `/api/games/{id}/my-result` | GET | Kết quả của người dùng trong trận |

### WebSocket

Trình duyệt mở `ws://localhost:5173/ws` khi chạy cục bộ hoặc `wss://quiz.testdemo.id.vn/ws` khi truy cập qua HTTPS. Mỗi lệnh có `type`, `requestId` và `payload`. Máy chủ dùng `requestId` để ghép phản hồi với lệnh và gửi kèm `serverTime`.

| Thao tác | Lệnh từ trình duyệt | Phản hồi hoặc sự kiện chính |
|---|---|---|
| Xác thực, giữ kết nối | `AUTH`, `PING` | `AUTH_OK`, `PONG`, `SESSION_REPLACED` |
| Theo dõi sảnh | `LOBBY_SUBSCRIBE`, `LOBBY_UNSUBSCRIBE` | `LOBBY_ROOMS` |
| Quản lý phòng | `CREATE_ROOM`, `JOIN_ROOM`, `LEAVE_ROOM`, `KICK_MEMBER`, `TRANSFER_HOST` | `ROOM_STATE`, `ROOM_UPDATED`, `ROOM_LEFT`, `MEMBER_KICKED`, `ROOM_CLOSED` |
| Trò chuyện | `SEND_CHAT` | `CHAT_MESSAGE`, `CHAT_HISTORY` |
| Cấu hình và bắt đầu | `UPDATE_ROOM_CONFIG`, `START_GAME` | `ROOM_STATE`, `GAME_STARTED`, `QUESTION_STARTED` |
| Nộp đáp án | `SUBMIT_ANSWER` với `roundId` và `choiceIds` | `ANSWER_RECORDED`, `QUESTION_TIMED_OUT`, `LEADERBOARD_UPDATED`, `PLAYER_FINISHED` |
| Rời hoặc kết thúc trận | `LEAVE_GAME`, `END_GAME` | `ROOM_LEFT`, `LEADERBOARD_UPDATED`, `GAME_FINISHED` |

Khi kết nối lại, trình duyệt gửi `AUTH`. Nếu người dùng vẫn ở phòng đang chơi, máy chủ gửi `GAME_RESUMED` kèm trạng thái trận và lượt còn mở nếu có. Hạn nộp giữ nguyên. Xem [mã kết nối phía client](source/client/src/connection.ts) và [bộ xử lý phía server](source/server/src/main/java/vn/quiz/RoomSocket.java).

## Kiểm thử và kết quả

Chạy từ thư mục gốc trong một cửa sổ lệnh riêng.

```bash
mvn -f source/server/pom.xml test
npm --prefix source/client run build
```

Lệnh build kiểm tra kiểu TypeScript và tạo thư mục `source/client/dist/`. Khi demo, frontend tiếp tục chạy bằng `npm run dev` trên cổng `5173`.

| Kiểm tra | Kết quả ghi nhận |
|---|---|
| Maven Surefire | 227 ca, 223 đạt, 4 bỏ qua, 0 lỗi và 0 thất bại |
| Frontend | TypeScript và Vite build thành công |
| HTTP qua Vite | `GET /api/auth/me` trả `401 UNAUTHENTICATED` khi chưa có phiên |
| WebSocket qua Vite | `/ws` trả `101 Switching Protocols` khi bắt tay cục bộ với origin localhost và tên miền demo |

## Cấu trúc dự án

```text
Web-quiz/
├── .env.example              Mẫu cấu hình chung
├── docker-compose.yml        MySQL và Spring Boot
├── docs/                     Báo cáo, hướng dẫn chạy và CSV mẫu
└── source/
    ├── client/
    │   ├── vite.config.ts    Cổng frontend, tên miền và proxy
    │   └── src/              Giao diện, kết nối, trạng thái phòng và trận
    └── server/
        ├── pom.xml           Cấu hình Maven
        └── src/
            ├── main/java/vn/quiz/             API, WebSocket và nghiệp vụ
            ├── main/resources/db/migration/   Lược đồ MySQL
            └── test/java/vn/quiz/             Kiểm thử backend
```

## Hướng phát triển

- [ ] Hỗ trợ câu hỏi có hình ảnh, âm thanh và kiểu câu hỏi điền đáp án
- [ ] Bảng xếp hạng toàn hệ thống và thống kê theo người chơi
- [ ] Chạy nhiều instance server (đồng bộ trạng thái phòng qua Redis pub/sub)
- [ ] Phân quyền quản trị chi tiết hơn và kiểm duyệt bộ đề chia sẻ
- [ ] Triển khai cố định trên cloud thay cho tunnel từ máy cá nhân

## Tài liệu tham khảo

- [Spring Boot – WebSockets](https://docs.spring.io/spring-framework/reference/web/websocket.html)
- [Spring Boot Reference Documentation](https://docs.spring.io/spring-boot/index.html)
- [Flyway Documentation](https://documentation.red-gate.com/flyway)
- [React](https://react.dev/) · [Vite](https://vite.dev/) · [Zustand](https://zustand.docs.pmnd.rs/) · [TanStack Query](https://tanstack.com/query)
- [MDN – The WebSocket API](https://developer.mozilla.org/en-US/docs/Web/API/WebSockets_API)
- [Cloudflare Tunnel](https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/)
