# Kế hoạch tính năng chat phòng chờ

**Trạng thái:** đã làm xong ngày 04/12/2026 (T1–T16 đã kiểm tra; T7 và T9 kiểm tra bằng unit test). **Ngày chốt:** 03/12/2026.
**Người làm:** Người 2, làm toàn bộ backend, frontend và test.
**Thời gian dự kiến:** khoảng 1 ngày, gồm cả test.

## 1. Mục tiêu

Người trong cùng phòng chờ nhắn tin cho nhau và thấy tin ngay, không cần tải lại trang.

| Làm trong bản này | Chưa làm |
|---|---|
| Nhắn tin chữ trong phòng chờ | Chat khi đang chơi |
| Xem 50 tin gần nhất khi vào phòng | Chat riêng, chat toàn hệ thống |
| Giữ tin khi mất mạng rồi vào lại | Gửi ảnh, sửa hoặc xóa tin |
| Chặn gửi quá nhanh | Thông báo "đang nhập…", lọc từ xấu |

## 2. Quy tắc

Các quy tắc CH1–CH4 lấy từ BR19 và giao thức trong tài liệu thiết kế. CH5–CH7 được bổ sung.

| Mã | Quy tắc |
|---|---|
| CH1 | Chỉ người đang ở trong phòng được gửi và nhận tin. Khách cũng được chat. |
| CH2 | Chỉ gửi được khi phòng ở trạng thái `WAITING`. |
| CH3 | Mỗi tin có 1–300 ký tự, sau khi bỏ khoảng trắng ở hai đầu. |
| CH4 | Mỗi người gửi tối đa 5 tin trong 10 giây. Người mới vào thấy 50 tin gần nhất, kể cả tin gửi trước khi vào. |
| CH5 | Server lấy người gửi từ kết nối, không tin tên hoặc mã người dùng do client gửi. |
| CH6 | Lưu MySQL thành công rồi mới gửi tin cho phòng. |
| CH7 | Tin luôn hiển thị là chữ thường, không chạy HTML. |

## 3. Hiện trạng

| Phần | Tình trạng |
|---|---|
| Bảng `room_messages` | Có, không cần migration mới |
| Giao diện chat | Có trong phòng giả lập `RoomPage.tsx` |
| Kiểu dữ liệu `SEND_CHAT`, `CHAT_MESSAGE` | Có trong `protocol.ts` |
| Server xử lý chat | Chưa có |
| Chat trong phòng thật `WaitingRoom.tsx` | Chưa có |

## 4. Luồng hoạt động

```text
Người gửi ── SEND_CHAT ──> Server
                            1. Kiểm tra phiên, độ dài, tốc độ gửi
                            2. Kiểm tra thành viên và trạng thái phòng
                            3. Lưu vào room_messages
Người gửi <── CHAT_MESSAGE ─┤ (kèm requestId)
Người khác <─ CHAT_MESSAGE ─┘ (requestId = null)
```

Khi vào phòng hoặc kết nối lại, server gửi thêm `CHAT_HISTORY`.

## 5. Giao thức

**Client gửi:**

```json
{
  "type": "SEND_CHAT",
  "requestId": "0f8fad5b-d9cb-469f-a165-70867728950e",
  "payload": { "content": "Sẵn sàng chưa?" }
}
```

**Server gửi tin mới:**

```json
{
  "type": "CHAT_MESSAGE",
  "requestId": null,
  "serverTime": 1796288983360,
  "payload": {
    "roomId": "7b1e0c52-1a2b-4c3d-8e4f-000000000001",
    "message": {
      "id": 125,
      "userId": 4,
      "displayName": "Huy",
      "content": "Sẵn sàng chưa?",
      "sentAt": "2026-12-03T09:09:43.360Z"
    }
  }
}
```

**Server gửi lịch sử:** `CHAT_HISTORY`, gồm `roomId` và `messages` xếp từ cũ đến mới.

**Mã lỗi:**

| Mã | Khi nào |
|---|---|
| `BAD_REQUEST` | Tin rỗng, quá dài hoặc chứa ký tự điều khiển |
| `ROOM_NOT_FOUND` | Người gửi không ở trong phòng nào |
| `FORBIDDEN` | Người gửi không còn là thành viên của phòng |
| `ROOM_NOT_WAITING` | Phòng đang chơi hoặc đã đóng |
| `RATE_LIMITED` | Gửi quá 5 tin trong 10 giây |

### Điểm khác tài liệu thiết kế

PDF đặt 50 tin vào `ROOM_STATE`. Kế hoạch này tách thành `CHAT_HISTORY`, vì:

- `ROOM_STATE` còn được gửi khi mời ra hoặc trao quyền, lúc đó không cần gửi lại tin cũ.
- Server lưu tạm các `ROOM_STATE` đã trả lời để chống gửi trùng. Nhét 50 tin vào sẽ tốn bộ nhớ.

## 6. Việc cần làm

### Backend (khoảng 3 giờ)

| File | Việc |
|---|---|
| `RoomService.java` | Thêm hàm lưu tin: kiểm tra phòng và thành viên, rồi ghi `room_messages` trong cùng transaction |
| `RoomService.java` | Thêm hàm lấy 50 tin: xếp theo `sent_at`, `id` giảm dần, lấy 50, rồi đảo lại; lấy tên từ `room_members` |
| `RoomSocket.java` | Xử lý `SEND_CHAT`: gửi tin cho thành viên, trả `CHAT_MESSAGE` cho người gửi |
| `RoomSocket.java` | Gửi `CHAT_HISTORY` sau `JOIN_ROOM` và sau khi `AUTH` vào lại phòng |
| `RoomSocket.java` | Đếm số tin theo người dùng trong bộ nhớ và dọn bộ đếm cũ trong `sweep()` |

Lưu ý khi viết:

- Đếm độ dài bằng `codePointCount`, để một emoji không bị tính thành hai ký tự.
- Bộ đếm gắn với người dùng, không gắn với kết nối. Nếu không, chỉ cần tải lại trang là gửi tiếp được.
- Chống gửi trùng dùng lại `requestId` có sẵn. Yêu cầu gửi lại không được tính thêm vào giới hạn 5 tin.

### Frontend (khoảng 3 giờ)

| File | Việc |
|---|---|
| `components/Chat.tsx` (mới) | Tách khung chat từ `RoomPage.tsx` để hai màn hình dùng chung |
| `connection.ts` | Nhận `CHAT_HISTORY` và `CHAT_MESSAGE`; gộp tin theo `roomId` và `id` |
| `backend-room-socket.ts` | Cho phép gửi `SEND_CHAT` và đưa tin vào `useLive.messages` |
| `WaitingRoom.tsx` | Thêm khung chat |
| `protocol.ts` | Bổ sung `CHAT_HISTORY` và `roomId` |

Lưu ý khi viết:

- `CHAT_HISTORY` có thể đến **trước** `ROOM_STATE`. Không được bỏ tin vì client chưa có thông tin phòng.
- Xóa tin cũ khi rời phòng hoặc sang phòng khác, để không lẫn tin.
- Chỉ xóa ô nhập **sau khi** gửi thành công. Khung chat giả lập hiện xóa ngay khi bấm gửi.
- Client hiện chỉ cho một yêu cầu chờ phản hồi. Vì vậy, khóa nút Gửi trong lúc chờ.
- Kiểm tra để một lỗi không hiện thành hai thông báo.
- Hiển thị bằng `{message.content}`, không dùng `dangerouslySetInnerHTML`.
- Giữ chế độ giả lập chạy được như trước.

### Test (khoảng 2 giờ)

Thêm vào `RoomServiceTest` và `RoomSocketTest`, rồi thử trên hai trình duyệt.

## 7. Tiêu chí hoàn thành

| Mã | Tình huống | Kết quả mong đợi |
|---|---|---|
| T1 | A gửi tin, A và B cùng phòng | Cả hai thấy đúng một tin |
| T2 | C ở phòng khác | C không nhận được tin |
| T3 | Người ngoài hoặc người bị mời ra gửi tin | Bị từ chối, không lưu |
| T4 | Tin rỗng; 300 ký tự; 301 ký tự | Lỗi; gửi được; lỗi |
| T5 | Tin có 300 emoji gửi thẳng đến server | Gửi được |
| T6 | Gửi 6 tin trong 10 giây | Tin thứ 6 báo `RATE_LIMITED` |
| T7 | Chờ hết 10 giây kể từ tin đầu | Gửi tiếp được |
| T8 | Tải lại trang để né giới hạn | Vẫn bị chặn |
| T9 | Gửi lại cùng `requestId` | Chỉ lưu một tin, không tính thêm vào giới hạn |
| T10 | Phòng có 60 tin, người mới vào | Thấy 50 tin cuối, đúng thứ tự |
| T11 | Mất mạng, có tin mới, rồi vào lại | Thấy tin đã lỡ trong 50 tin gần nhất, không bị lặp |
| T12 | Phòng đang chơi | Server từ chối, ô nhập bị khóa |
| T13 | Gửi `<script>alert(1)</script>` | Hiện thành chữ, không chạy |
| T14 | Lưu MySQL thất bại | Không ai nhận tin, người gửi thấy lỗi và không mất chữ đã gõ |
| T15 | Màn hình rộng 375px | Khung chat không tràn ngang |
| T16 | Rời phòng A, vào phòng B | Không thấy tin của phòng A |

T12 cần phòng ở trạng thái đang chơi. Khi phần trận chưa xong, test phía server bằng dữ liệu giả; test giao diện sau.

## 8. Rủi ro

| Rủi ro | Cách xử lý |
|---|---|
| Server gửi tin khi còn khóa phòng, nên một người mạng chậm có thể làm cả phòng chờ | Chấp nhận khi demo nhỏ. Về sau thêm hàng đợi gửi tin cho từng người |
| Server khởi động lại thì mất bộ đếm tốc độ và bộ nhớ chống gửi trùng | Chấp nhận trong bản này |
| Server khởi động lại sẽ đóng phòng chờ | Tin vẫn còn trong MySQL nhưng không xem lại được từ giao diện |
| Sửa chung `RoomSocket.java` với Người 1 và Người 3 | Làm nhánh riêng, lấy `main` mới nhất về thường xuyên, ghép sớm |
| Người chơi đổi tên khi vào lại phòng | Tin cũ hiện theo tên mới; chấp nhận trong bản này |

## 9. Thứ tự làm

1. Tạo nhánh riêng cho chat.
2. Làm backend và unit test.
3. Làm giao diện, nối vào phòng thật.
4. Thử T1–T16; phần giao diện của T12 thử sau khi có trận chơi.
5. Ghép vào `main`.

## 10. Quyết định đã chốt

- Dùng `CHAT_HISTORY` riêng thay vì đặt tin cũ trong `ROOM_STATE`.
- Khách được chat.
- Người mới vào xem được 50 tin cũ.
