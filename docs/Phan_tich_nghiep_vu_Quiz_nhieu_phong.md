# Phân tích nghiệp vụ hệ thống Quiz trực tuyến nhiều phòng

**Tên đề tài:** Xây dựng hệ thống Quiz trực tuyến nhiều phòng sử dụng TCP, WebSocket và REST API bằng Java.

**Ngày tổng hợp:** 10/11/2026.

Tài liệu tổng hợp thiết kế nghiệp vụ, phân công theo tính năng và kế hoạch thực hiện của nhóm 3 người trong 3 tuần. Hệ thống tổ chức các trận Quiz theo phòng: mỗi người chơi làm bài theo tiến độ riêng, mỗi câu có thời hạn riêng, trả lời đúng càng sớm thì điểm càng cao. Sau khi trận bắt đầu, server tự điều khiển toàn bộ quá trình; chủ phòng có thể rời mà trận vẫn tiếp tục.

## 1. Mục tiêu và phạm vi

### 1.1. Mục tiêu

- Cho phép người dùng tạo hoặc tham gia phòng Quiz qua trình duyệt.
- Cho phép nhiều phòng hoạt động đồng thời, độc lập về người chơi, bộ đề, thời hạn và điểm.
- Tự động gửi câu tiếp theo cho từng người khi họ trả lời hoặc hết giờ.
- Chấm điểm tại server theo độ chính xác và thời gian trả lời.
- Lưu bộ đề, câu hỏi, kết quả trận và trạng thái trả lời để xem lại lịch sử.
- Thể hiện giao tiếp client–server, WebSocket, quản lý trạng thái và xử lý đồng thời trong môn Lập trình mạng.

### 1.2. Phạm vi bản chính

| Nhóm chức năng | Nội dung |
|---|---|
| Phòng và người chơi | Nhập tên, tạo/vào/thoát phòng, phòng chờ, cập nhật thành viên và xử lý mất kết nối. |
| Bộ đề và câu hỏi | Tạo, sửa, xóa/ngừng sử dụng bộ đề và câu hỏi; mỗi câu có 4 lựa chọn và 1 đáp án đúng. |
| Trận chơi | Cấu hình bộ đề và thời gian, bắt đầu, gửi câu riêng cho từng người, nhận đáp án, tự chuyển câu và kết thúc. |
| Điểm và kết quả | Tính điểm giảm theo thời gian, bảng điểm, lưu kết quả và xem lịch sử. |

Đăng nhập tài khoản, khôi phục phiên sau khi mất kết nối, câu hỏi ảnh/video và triển khai Internet là các phần mở rộng sau bản chính. Bản chính dùng tên hiển thị và định danh người chơi do server cấp.

## 2. Tác nhân và trách nhiệm

| Tác nhân | Trách nhiệm và quyền |
|---|---|
| Chủ phòng | Tạo phòng, chọn bộ đề, cấu hình thời gian và bắt đầu trận. Không phải duy trì kết nối sau khi trận đã bắt đầu. |
| Người chơi | Nhập tên, vào phòng đang chờ, trả lời câu hỏi theo tiến độ riêng và xem kết quả. |
| Người quản lý nội dung | Thao tác trên màn hình quản lý bộ đề/câu hỏi và xem lịch sử. Cách cấp quyền quản lý nội dung cần được nhóm thống nhất trước khi triển khai. |
| Server | Xác thực quyền thao tác, quản lý phòng, quyết định thời hạn, nhận đáp án, chấm điểm, chuyển câu và lưu kết quả. |

Vai trò chủ phòng và người chơi cần được biểu diễn rõ trong chương trình. Quy ước cơ sở của bản thiết kế là chủ phòng điều khiển khởi tạo trận, những người được ghi vào danh sách tham gia sẽ làm bài. Nếu nhóm muốn chủ phòng cũng làm bài, phải ghi nhận chủ phòng như một người tham gia ngay khi chốt danh sách; quy tắc chấm điểm áp dụng như các người chơi khác.

## 3. Luồng nghiệp vụ tổng quát

1. Người dùng mở website và nhập tên hiển thị.
2. Chủ phòng tạo phòng; server cấp mã phòng.
3. Người chơi nhập mã để tham gia; server kiểm tra phòng và cập nhật danh sách thành viên.
4. Chủ phòng chọn bộ đề và thời gian mỗi câu.
5. Chủ phòng bấm **Bắt đầu**.
6. Server kiểm tra điều kiện, chốt danh sách người tham gia và chụp lại bộ câu hỏi dùng cho trận.
7. Server tạo tiến độ riêng cho từng người và gửi câu đầu tiên.
8. Với từng người: trả lời hoặc hết giờ → chốt câu → tính điểm → tự gửi câu tiếp theo.
9. Người làm hết bộ đề được ghi nhận hoàn thành và xem kết quả cá nhân.
10. Khi trận kết thúc, server chốt bảng điểm và lưu kết quả để xem lại lịch sử.

Ví dụ: A trả lời câu 1 và chuyển sang câu 2, trong khi B vẫn đang làm câu 1. Tiến độ của A không làm thay đổi câu hiện tại hoặc thời hạn của B.

## 4. Quy tắc nghiệp vụ

### 4.1. Phòng và thành viên

| Mã | Quy tắc |
|---|---|
| BR01 | Mỗi phòng có mã riêng, chủ phòng và danh sách thành viên riêng. |
| BR02 | Chỉ được tham gia phòng khi phòng đang chờ. |
| BR03 | Tên hiển thị không rỗng và không trùng trong cùng phòng sau khi chuẩn hóa khoảng trắng và chữ hoa/thường. |
| BR04 | Mỗi phiên người chơi chỉ tham gia một phòng tại một thời điểm. |
| BR05 | Server xác định người gửi từ phiên kết nối; không tin định danh hoặc quyền chủ phòng do client tự khai. |
| BR06 | Trước khi bắt đầu, chỉ chủ phòng được chọn bộ đề, thời gian và yêu cầu bắt đầu. |
| BR07 | Nếu chủ phòng rời khi còn đang chờ, chuyển quyền cho thành viên vào sớm nhất còn kết nối; nếu không còn ai thì đóng phòng. |

### 4.2. Bắt đầu trận

- Phòng phải đang chờ và yêu cầu phải đến từ chủ phòng.
- Phải có bộ đề hợp lệ, có câu hỏi và có ít nhất một người tham gia làm bài.
- Thời gian mỗi câu phải là số dương; giới hạn cấu hình cụ thể do nhóm chốt.
- Server chốt danh sách tham gia, bộ đề, thứ tự câu hỏi và cấu hình thời gian khi nhận bắt đầu hợp lệ.
- Sửa hoặc xóa bộ đề gốc sau đó không được làm thay đổi trận đang diễn ra.
- Gửi lại yêu cầu bắt đầu không được tạo thêm một trận cho cùng phòng đang chơi.

### 4.3. Tiến độ và thời hạn riêng

| Nội dung | Quy định |
|---|---|
| Thời gian mặc định đề xuất | 30 giây/câu; cấu hình trước trận. Bản đầu có thể dùng cùng một mức thời gian cho mọi câu của trận. |
| Bắt đầu tính giờ | Server xác lập thời điểm bắt đầu và thời hạn khi kích hoạt câu cho người chơi đó. |
| Trả lời còn hạn | Server ghi nhận đúng một lần, tính điểm rồi gửi câu tiếp theo ngay cho người đó. |
| Trả lời sai | Ghi 0 điểm và chuyển ngay sang câu tiếp theo. |
| Không trả lời | Khi hết hạn, server ghi 0 điểm với trạng thái hết giờ và tự chuyển câu. |
| Câu tiếp theo | Có một khoảng thời gian mới; thời gian thừa của câu trước không cộng dồn. |
| Câu đã chốt | Không đổi đáp án, làm lại hoặc cộng điểm thêm. |
| Đồng hồ giao diện | Chỉ hiển thị thời gian còn lại; server là nơi quyết định hết hạn. |

Server vẫn kiểm tra thời hạn khi nhận đáp án, kể cả khi tác vụ hết giờ chưa kịp chạy. Đáp án được nhận đúng tại hoặc sau thời hạn được xem là quá hạn.

Client không được tự yêu cầu câu mới để đặt lại đồng hồ. Nếu bổ sung khôi phục khi tải lại trang, phải dùng lại tiến độ và thời hạn cũ do server giữ; không cấp thêm thời gian.

### 4.4. Công thức điểm

Thông số cơ sở đề xuất: tối đa **100 điểm/câu**. Chỉ câu trả lời đúng và còn hạn mới được tính điểm theo thời gian.

```text
T = thời gian cho phép của câu, tính bằng mili giây
R = thời gian còn lại tại lúc server nhận đáp án, tính bằng mili giây

Nếu đúng và còn hạn:
    điểm = max(1, floor(100 × R / T))
Nếu sai hoặc hết giờ:
    điểm = 0
```

Điểm tối đa được giới hạn ở 100. Dùng cùng đơn vị mili giây để tránh mất độ chính xác do làm tròn số giây quá sớm.

| Ví dụ với T = 30 giây | Điểm | Trạng thái câu |
|---|---:|---|
| Đúng sau 5 giây | 83 | `CORRECT` |
| Đúng sau 15 giây | 50 | `CORRECT` |
| Đúng sau 25 giây | 16 | `CORRECT` |
| Sai ở bất kỳ thời điểm còn hạn nào | 0 | `WRONG` |
| Không trả lời đến hết hạn | 0 | `TIMEOUT` |

Tổng điểm bằng tổng điểm các câu đã chốt. Bảng điểm sắp theo tổng điểm giảm dần; bằng điểm thì đồng hạng. Bảng tổng kết phải thể hiện người hoàn thành và người đã rời trận.

### 4.5. Thoát và mất kết nối

| Tình huống | Xử lý |
|---|---|
| Chủ phòng rời sau khi server đã xác nhận bắt đầu | Trận tiếp tục; không hủy tiến độ hoặc bộ định thời của người chơi khác. Không cần chủ phòng bấm chuyển câu. |
| Người chơi đang làm bài rời hoặc mất kết nối | Giữ các câu và điểm đã ghi nhận, đánh dấu người đó rời trận; những người khác tiếp tục. |
| Người đã hoàn thành đóng trình duyệt | Giữ trạng thái hoàn thành và kết quả; không đổi thành rời trận. |
| Tất cả người đang tham gia đều rời trước khi ai hoàn thành | Hủy trận, dừng các bộ định thời và lưu kết quả phần đã chơi. |
| Không còn người đang làm bài và có người đã hoàn thành | Chốt trận, lưu bảng tổng kết cùng trạng thái từng người. |

Trận đã kết thúc không được đổi thành đã hủy chỉ vì các trình duyệt đóng sau đó. Bản chính chưa yêu cầu quay lại trận sau mất kết nối; việc triển khai thêm phải giữ nguyên tiến độ và thời hạn.

## 5. Các ca sử dụng chính

| Mã | Ca sử dụng | Điều kiện và luồng chính | Kết quả |
|---|---|---|---|
| UC01 | Tạo phòng | Nhập tên → yêu cầu tạo → server cấp mã và gán chủ phòng. | Phòng chờ được tạo. |
| UC02 | Vào phòng | Nhập tên/mã → kiểm tra tồn tại, trạng thái và tên trùng → thêm thành viên. | Danh sách phòng cập nhật cho đúng thành viên. |
| UC03 | Quản lý bộ đề/câu hỏi | Người có quyền quản lý nhập nội dung → server kiểm tra → lưu database. | Bộ đề hợp lệ có thể được chọn để chơi. |
| UC04 | Bắt đầu trận | Chủ phòng chọn đề/thời gian → server kiểm tra → chốt cấu hình và danh sách. | Mỗi người tham gia nhận câu đầu với thời hạn riêng. |
| UC05 | Trả lời câu hỏi | Gửi mã lượt và lựa chọn → kiểm tra phiên, lượt, thời hạn, trạng thái → chấm và chốt câu. | Điểm được cập nhật một lần; gửi câu kế tiếp riêng cho người đó. |
| UC06 | Hết giờ câu hỏi | Bộ định thời đến hạn → kiểm tra câu vẫn mở → chốt `TIMEOUT`. | 0 điểm, không có lựa chọn; tự chuyển câu. |
| UC07 | Hoàn thành bài | Người chơi đã chốt hết các câu. | Ghi hoàn thành, hiển thị kết quả cá nhân và kiểm tra điều kiện kết thúc trận. |
| UC08 | Xem lịch sử | Mở danh sách trận → chọn trận → truy vấn kết quả đã lưu. | Xem trạng thái trận, điểm và chi tiết câu đúng/sai/hết giờ. |

### Ngoại lệ của UC05

- Đáp án thuộc lượt cũ hoặc không phải câu hiện tại: từ chối, không cộng điểm và không chuyển thêm câu.
- Gửi trùng: trả kết quả đã ghi nhận hoặc thông báo trùng; không chấm lại.
- Đáp án và tác vụ hết giờ đến cùng lúc: server chốt nguyên tử theo từng lượt; chỉ một kết quả có hiệu lực.
- Lựa chọn không thuộc câu hỏi: báo lỗi, không ghi nhận đáp án đó.

## 6. Trạng thái cần quản lý

| Đối tượng | Trạng thái |
|---|---|
| Phòng/trận | `WAITING` → `RUNNING` → `FINISHED`; có thể thành `CANCELLED` khi thỏa điều kiện hủy. |
| Người tham gia trận | `PLAYING`, `COMPLETED`, `LEFT`. |
| Lượt câu của từng người | `ACTIVE` → một trong `CORRECT`, `WRONG`, `TIMEOUT`. |

Mỗi người đang chơi cần có: định danh người chơi, mã trận, vị trí câu hiện tại, mã lượt câu, thời điểm bắt đầu, thời hạn, tổng điểm và trạng thái tham gia.

Mã lượt câu phải xác định được câu đang mở của đúng người trong đúng trận. Các tác vụ hết giờ và đáp án đều phải đối chiếu mã này để không tác động nhầm câu tiếp theo.

## 7. Dữ liệu nghiệp vụ

Đây là mô hình logic đề xuất; nhóm cần chốt tên cột, kiểu dữ liệu và quan hệ trước khi viết SQL.

| Nhóm dữ liệu | Trường thông tin chính | Người phụ trách tính năng |
|---|---|---|
| `quiz_sets` | Mã bộ đề, tên, mô tả, trạng thái sử dụng. | Người 2 |
| `questions` | Mã câu, mã bộ đề, nội dung, thứ tự. | Người 2 |
| `choices` | Mã lựa chọn, mã câu, nội dung, đánh dấu đáp án đúng. | Người 2 |
| `games` | Mã trận, mã phòng, thông tin bộ đề đã dùng, cấu hình thời gian, bắt đầu/kết thúc, trạng thái. | Người 3 |
| `game_players` | Mã trận, định danh và tên người chơi, tổng điểm, thứ hạng, trạng thái hoàn thành/rời. | Người 3 ghi; người 2 đọc lịch sử. |
| `game_answers` | Mã người tham gia, thứ tự/mã lượt câu, thông tin câu đã dùng, lựa chọn đã chọn, thời hạn, thời gian nhận đáp án, điểm, trạng thái. | Người 3 ghi; người 2 đọc lịch sử. |

Phòng, kết nối và bộ định thời đang chạy được quản lý trong bộ nhớ server. Bộ đề và kết quả được lưu trong database. Câu hết giờ lưu `selectedChoice = null`, `score = 0`, `status = TIMEOUT`.

Lịch sử phải phản ánh dữ liệu lúc chơi, kể cả khi câu hỏi gốc được sửa sau này. Nhóm cần lưu bản chụp thông tin cần thiết hoặc dùng phiên bản dữ liệu; các bộ đề đã được tham chiếu nên ngừng sử dụng/xóa mềm thay vì làm hỏng lịch sử.

Việc lưu kết quả phải tránh ghi trùng trận hoặc cộng trùng đáp án khi cùng một sự kiện được xử lý lại. Không xóa kết quả đã ghi nhận khi người chơi rời.

## 8. Giao tiếp và công nghệ dự kiến

| Thành phần | Phương án |
|---|---|
| FE | HTML, CSS, JavaScript. |
| BE | Java và Spring Boot; một server chung cho cả ba nhóm tính năng. |
| Lưu trữ | MySQL; truy cập bằng JDBC hoặc Spring JDBC. |
| Giao tiếp dữ liệu thông thường | HTTP REST API. |
| Giao tiếp phòng và trận | WebSocket trên TCP trong phương án triển khai dự kiến. |
| Dữ liệu trao đổi | JSON. |
| Quản lý dự án | Maven, Git/GitHub. |

### 8.1. API đề xuất

| Nghiệp vụ | API |
|---|---|
| Danh sách/tạo bộ đề | `GET /api/quiz-sets`, `POST /api/quiz-sets` |
| Sửa/xóa bộ đề | `PUT /api/quiz-sets/{id}`, `DELETE /api/quiz-sets/{id}` |
| Quản lý câu hỏi của bộ đề | `GET /api/quiz-sets/{id}/questions`, `POST /api/quiz-sets/{id}/questions` |
| Sửa/xóa câu hỏi | `PUT /api/questions/{id}`, `DELETE /api/questions/{id}` |
| Lịch sử và chi tiết trận | `GET /api/games`, `GET /api/games/{id}` |

Các API quản lý câu hỏi và đáp án đúng phải được giới hạn cho vai trò quản lý nội dung. Dữ liệu gửi cho người đang chơi không chứa đáp án đúng; BE trận lấy đầy đủ bộ đề qua phần xử lý nội bộ trên server.

### 8.2. Thông điệp WebSocket đề xuất

| Chiều | Thông điệp | Nội dung |
|---|---|---|
| Client → server | `CREATE_ROOM`, `JOIN_ROOM`, `LEAVE_ROOM` | Thao tác phòng. |
| Client → server | `START_GAME` | Bắt đầu với bộ đề và thời gian được chọn. |
| Client → server | `SUBMIT_ANSWER` | Gửi mã trận, mã lượt câu và lựa chọn. |
| Server → client | `ROOM_UPDATED` | Danh sách thành viên và trạng thái phòng. |
| Server → client | `GAME_STARTED` | Xác nhận trận đã bắt đầu. |
| Server → đúng người chơi | `QUESTION_STARTED` | Câu hỏi, lựa chọn, mã lượt, thời gian server và thời hạn của riêng người đó. |
| Server → đúng người chơi | `ANSWER_RECORDED` | Xác nhận đáp án đã được chốt, điểm câu và tổng điểm. |
| Server → đúng người chơi | `QUESTION_TIMED_OUT` | Câu hết giờ, 0 điểm. |
| Server → đúng người chơi | `PLAYER_FINISHED` | Người chơi đã hoàn thành bộ câu hỏi. |
| Server → phòng | `SCORE_UPDATED`, `GAME_FINISHED` | Cập nhật điểm và bảng tổng kết. |
| Server → client | `ERROR` | Mã lỗi, thông báo và mã yêu cầu liên quan. |

Trong luồng chơi, server chủ động gửi câu tiếp theo sau khi chốt câu hiện tại. Client không dùng lệnh chuyển câu của chủ phòng.

Ví dụ yêu cầu trả lời:

```json
{
  "type": "SUBMIT_ANSWER",
  "requestId": "req-001",
  "roomId": "ROOM01",
  "payload": {
    "gameId": "game-001",
    "roundId": "player-02-round-03",
    "choiceId": 12
  }
}
```

`requestId` dùng để đối chiếu phản hồi và xử lý gửi trùng. Client không gửi điểm hoặc thời gian dùng để quyết định điểm; server tự xác định các giá trị này.

## 9. Phân công theo tính năng

Mỗi người làm trọn FE, BE và truy cập dữ liệu phục vụ phần mình; cùng thống nhất schema và giao thức.

| Thành viên | Tính năng | FE | BE và dữ liệu |
|---|---|---|---|
| Người 1 | Phòng và người chơi | Nhập tên, danh sách phòng, tạo/vào phòng, phòng chờ; JavaScript gửi/nhận sự kiện phòng. | Quản lý phiên, mã phòng, thành viên, quyền chủ phòng, rời/mất kết nối; trạng thái phòng độc lập. |
| Người 2 | Bộ đề, câu hỏi và lịch sử | Màn hình quản lý nội dung, danh sách trận và chi tiết kết quả; JavaScript gọi API. | API và dữ liệu bộ đề/câu hỏi/lựa chọn; kiểm tra dữ liệu; truy vấn lịch sử do người 3 lưu. |
| Người 3 | Trận chơi và chấm điểm | Cấu hình trận, câu hỏi, đồng hồ riêng, gửi đáp án, điểm và kết quả. | Bắt đầu trận, tiến độ/thời hạn từng người, tự chuyển câu, tính điểm, kết thúc; lưu trận, người tham gia và từng câu đã chốt. |

### Điểm bàn giao

1. Người 1 cung cấp cho người 3 thông tin phòng, danh sách tham gia, quyền chủ phòng và sự kiện thành viên rời.
2. Người 2 cung cấp cho người 3 bộ câu hỏi hợp lệ để chạy trận, bao gồm đáp án đúng trong phần nội bộ server.
3. Người 3 thống nhất với người 2 schema kết quả để người 2 truy vấn lịch sử.
4. Người 1 và 3 dùng chung cấu hình/định tuyến WebSocket; tránh tạo hai cơ chế kết nối không tương thích.
5. Cả nhóm quy định tên API, thông điệp, mã lỗi và cấu trúc JSON ngay tuần 1.

## 10. Roadmap ba tuần

Các mốc tính từ khi nhóm bắt đầu; đây là lịch mục tiêu nội bộ.

### Tuần 1 — Chốt thiết kế và dựng nền

1. Tạo repo chung từ starter, đọc hướng dẫn và cập nhật thông tin nhóm.
2. Chốt luồng, quy tắc điểm, trạng thái, schema và giao thức trong tài liệu này.
3. Dựng chung Spring Boot, FE, kết nối database và WebSocket thử nghiệm.
4. Người 1 làm trọn tạo/vào phòng và phòng chờ.
5. Người 2 tạo bộ đề mẫu, API và màn hình cơ bản để đọc/thêm câu hỏi.
6. Người 3 làm màn hình chơi mẫu, mô hình tiến độ từng người và gửi câu đầu qua WebSocket.
7. Ghép thử: tạo phòng → tham gia → chọn đề → bắt đầu → mỗi người nhận câu đầu.

**Mốc cuối tuần:** nhiều trình duyệt kết nối được, có hai phòng riêng và có dữ liệu câu hỏi thật để tích hợp.

### Tuần 2 — Hoàn thiện trận và dữ liệu

1. Người 1 hoàn thiện quyền chủ phòng, rời phòng và xử lý mất kết nối.
2. Người 2 hoàn thiện quản lý bộ đề/câu hỏi, kiểm tra dữ liệu, API và giao diện lịch sử.
3. Người 3 hoàn thiện thời hạn riêng, nhận đáp án, điểm giảm theo thời gian, tự chuyển câu và lưu kết quả.
4. Ghép một trận hoàn chỉnh: có người làm nhanh hơn, người trả lời sai và người để hết giờ.
5. Cho chủ phòng rời sau bắt đầu và xác nhận trận tiếp tục.
6. Chạy ít nhất hai phòng đồng thời, thử thêm ba phòng và kiểm tra lịch sử.

**Mốc cuối tuần:** hoàn thành được trận theo luật mới; điểm, trạng thái câu và lịch sử chính xác.

### Tuần 3 — Kiểm thử và bàn giao

1. Kiểm thử các ca ở mục 11 trên nhiều trình duyệt và ít nhất hai máy trong LAN.
2. Sửa lỗi theo chủ sở hữu tính năng; chạy lại ca bị ảnh hưởng sau khi sửa.
3. Hoàn thiện README, schema/dữ liệu mẫu, sơ đồ, ảnh kết quả và báo cáo.
4. Tải lại repo vào thư mục mới và chạy đúng hướng dẫn để kiểm tra khả năng bàn giao.
5. Ghép bản hoàn chỉnh, tập demo và chuẩn bị giải thích code của từng người.

**Mốc cuối tuần:** chạy được theo README và có kết quả kiểm thử, demo nhiều phòng, lưu/xem lại kết quả.

## 11. Tiêu chí nghiệm thu

| Mã | Tình huống | Kết quả mong đợi |
|---|---|---|
| T01 | Tạo/vào phòng từ nhiều trình duyệt | Thành viên và sự kiện thuộc đúng phòng. |
| T02 | A trả lời trước B | A nhận câu sau, B vẫn giữ câu và thời hạn của mình. |
| T03 | Cùng câu, trả lời đúng ở các thời điểm khác nhau | Trả lời sớm nhận điểm cao hơn theo công thức. |
| T04 | Trả lời sai | 0 điểm, trạng thái `WRONG`, chuyển câu ngay. |
| T05 | Không trả lời | 0 điểm, trạng thái `TIMEOUT`, không có lựa chọn; tự chuyển câu. |
| T06 | Gửi đáp án hai lần hoặc mã lượt cũ | Không cộng trùng điểm và không bỏ qua thêm câu. |
| T07 | Đáp án đến tại hoặc sau hạn | Không được tính là trả lời còn hạn; câu chỉ chốt một lần. |
| T08 | Chủ phòng rời sau khi trận bắt đầu | Người chơi còn lại tiếp tục; thời hạn và điểm không bị đặt lại. |
| T09 | Người chơi rời | Giữ điểm/câu đã ghi nhận, đánh dấu rời; không ảnh hưởng người khác. |
| T10 | Hai phòng chạy đồng thời; thử thêm ba phòng | Người chơi, bộ đề, tiến độ, thời hạn và kết quả độc lập. |
| T11 | Sửa bộ đề trong khi có trận đang chạy | Trận đang chơi tiếp tục dùng bản đã chốt. |
| T12 | Nhiều trận lưu kết quả cùng lúc | Không ghi đè hoặc gắn kết quả sang trận khác. |
| T13 | Khởi động lại server rồi xem lịch sử | Đọc lại đúng bộ đề và kết quả đã lưu; không yêu cầu khôi phục trận đang dở trong bản chính. |
| T14 | Tất cả người tham gia rời trước khi hoàn thành | Trận được hủy và lưu kết quả phần đã chơi. |
| T15 | Client chờ mạng hoặc nhận lỗi | Giao diện vẫn phản hồi; thể hiện rõ đang gửi, đã ghi nhận hoặc có lỗi. |

## 12. Tổ chức repo và sản phẩm bàn giao

```text
README.md
INSTRUCTION.md
statics/
source/
  client/
  server/
  common/        # Nếu cần module dùng chung
```

- Giữ nguyên `INSTRUCTION.md`; cập nhật mô tả, công nghệ, giao thức và hướng dẫn chạy trong README gốc.
- Đặt toàn bộ mã nguồn trong `source/`; sơ đồ và ảnh minh họa trong `statics/`.
- Có script tạo database, dữ liệu mẫu và hướng dẫn cấu hình kết nối.
- Có hướng dẫn chạy nhiều client, kịch bản demo và bảng kết quả kiểm thử.
- Lịch sử commit thể hiện đóng góp của cả ba người; mỗi người giải thích được phần mình thực hiện.

Repo tham chiếu: [jnp-project-starter](https://github.com/hungdn1701/jnp-project-starter).

## 13. Các chi tiết cần chốt khi bắt đầu triển khai

- Chủ phòng chỉ điều khiển hay đồng thời tham gia trả lời; cách xác định danh sách người làm bài.
- Cơ chế cấp quyền quản lý bộ đề/câu hỏi, đặc biệt với thao tác xem đáp án đúng và sửa/xóa dữ liệu.
- Khoảng thời gian cấu hình tối thiểu/tối đa và số lượng người dự kiến cho mỗi phòng.
- Cách trình bày người rời trận trong bảng xếp hạng; có tách danh sách người hoàn thành và người rời hay không.
- Hỗ trợ khôi phục sau mất kết nối có thuộc phạm vi ba tuần hay để mở rộng.

Các mốc 30 giây/câu và 100 điểm tối đa/câu là thông số cơ sở đã đề xuất để nhóm dùng thống nhất khi thử nghiệm. Quy tắc cốt lõi giữ nguyên: đúng nhanh được điểm cao hơn, sai/hết giờ 0 điểm, tự chuyển câu riêng từng người và server quyết định kết quả.
