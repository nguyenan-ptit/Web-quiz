# Rà soát dự án Web Quiz

Rà soát ngày 08/12/2026. Các mục 2–8 đã sửa. Mục 1 được giữ theo quyết định của người dùng.

**Phạm vi.** Đã đối chiếu các tuyến React, đăng nhập, phòng chờ và chat, cấu hình và chơi lại sau mất kết nối, quản lý bộ đề, chia sẻ, nhập CSV, thống kê, lịch sử, trang quản trị, cấu hình Vite, Docker Compose và migration. Luồng chính là React → REST hoặc WebSocket → dịch vụ Java → MySQL. Tác vụ định kỳ của server cũng chốt lượt rồi gửi sự kiện qua WebSocket. Frontend build thành công. Maven ghi nhận 220 ca đạt và 4 ca bỏ qua.

## Trạng thái các phát hiện

Giữ số mục 1–3 để đối chiếu các lần rà trước. Mục 1 đã được người dùng chấp nhận bỏ qua. Các mục 2–8 đã sửa.

1. **[P1 - CRITICAL · Đã chọn bỏ qua] API chi tiết trận để lộ đáp án trong khi chơi.** Với trận `RUNNING`, server vẫn trả trạng thái chấm và các lựa chọn đã gửi của người khác. [GameHistoryService.java](source/server/src/main/java/vn/quiz/GameHistoryService.java#L263)

2. **[P2 - MAJOR · Đã sửa] Gửi câu kế tiếp ngay sau thông báo hết giờ.** Server gửi câu riêng cho người vừa hết lượt trước khi đọc bảng điểm. Nếu truy vấn bảng điểm lỗi, server ghi log và tiếp tục xử lý các lượt còn lại. Kiểm thử WebSocket kiểm tra thứ tự gửi, người nhận và cả trường hợp đọc bảng điểm thất bại. [RoomSocket.java](source/server/src/main/java/vn/quiz/RoomSocket.java#L422) · [RoomSocketTest.java](source/server/src/test/java/vn/quiz/RoomSocketTest.java#L89)

3. **[P2 · Đã sửa] Chốt trận và chuẩn bị kết quả trong cùng giao dịch.** Đã gây lỗi truy vấn trạng thái phòng cuối trận trên MySQL biệt lập. Khi nộp câu cuối, điểm và lượt được hoàn tác; gửi lại chỉ tính điểm một lần và chủ phòng nhận kết quả. Khi hết giờ câu cuối, tác vụ định kỳ cũng hoàn tác rồi tự chốt lại sau khi truy vấn hoạt động. [RoomSocket.java](source/server/src/main/java/vn/quiz/RoomSocket.java#L310)

4. **[P2 · Đã sửa] Dọn dữ liệu khi đổi phiên.** Đăng xuất, đăng nhập lại sau khi hết phiên và chuyển từ khách sang tài khoản dùng chung hàm dọn kết nối, cache và danh tính. Đã kiểm tra trên Edge với API và WebSocket giả lập: tài khoản thứ hai mở lịch sử trong cùng tab khi phản hồi bị trì hoãn và chỉ thấy dữ liệu của mình. [use-clear-session.ts](source/client/src/lib/use-clear-session.ts)

5. **[P2 · Đã sửa] Bật chia sẻ đồng thời trả cùng mã.** Backend khóa dòng bộ đề khi đọc mã. Đã gửi 12 yêu cầu đồng thời đến backend với MySQL 8, nhận cùng một mã và mở được liên kết. [QuizSetService.java](source/server/src/main/java/vn/quiz/QuizSetService.java#L302)

6. **[P3 · Đã sửa] Trang hồ sơ và quản trị mô phỏng chỉ được đăng ký khi bật mock.** Đã kiểm tra trên Edge ở chế độ backend thật với danh tính quản trị giả lập: cả hai đường dẫn đều hiện trang “Không tìm thấy trang”. [App.tsx](source/client/src/App.tsx#L79)

7. **[P2 · Đã sửa] Cô lập lỗi chốt lượt giữa các phòng.** Khi xử lý một lượt thất bại, server ghi log kèm mã lượt và phòng, tiếp tục quét các lượt còn lại. Lượt còn mở được xét lại ở lần quét kế tiếp. Kiểm thử mô phỏng hai phòng và lỗi truy cập dữ liệu ở phòng đầu. [RoomSocket.java](source/server/src/main/java/vn/quiz/RoomSocket.java#L457)

8. **[P2 · Đã sửa] Chỉ gửi lại các dòng CSV cần sửa.** Backend trả nội dung các bản ghi lỗi cùng tiêu đề gốc nếu có. Hộp nhập thay văn bản bằng nội dung này; khi tất cả các dòng đã được thêm, ô nhập trống. Kiểm thử nhập lại bao gồm câu có dấu phẩy, dấu ngoặc kép và xuống dòng trong một ô. [QuizSetService.java](source/server/src/main/java/vn/quiz/QuizSetService.java#L496) · [QuizEditorPage.tsx](source/client/src/pages/QuizEditorPage.tsx#L456)

9. **[P2 · Mở] Mất phản hồi sau khi server đã lưu CSV có thể khiến lần thử lại thêm trùng câu.** Giao diện chỉ thay nội dung bằng các dòng lỗi khi nhận kết quả thành công. Nếu kết nối đứt sau khi giao dịch đã lưu, bấm nhập lại gửi nguyên nội dung. Endpoint hiện chỉ nhận CSV. Nên cấp mã cho mỗi lần nhập, giữ mã khi thử lại cùng yêu cầu và lưu kết quả theo mã trong giao dịch nhập. Xác định qua mã nguồn, chưa tái hiện bằng ngắt mạng. [QuizEditorPage.tsx](source/client/src/pages/QuizEditorPage.tsx#L454) · [QuizSetController.java](source/server/src/main/java/vn/quiz/QuizSetController.java#L129)

10. **[P3 · Mở] Có thể gửi nội dung cũ khi vừa chọn tệp CSV.** Trong lúc chờ đọc tệp, nút nhập vẫn cho gửi nếu ô đang có nội dung. Nên khóa nút đến khi đọc xong tệp được chọn sau cùng và báo lỗi nếu đọc thất bại. Xác định qua mã nguồn, chưa tái hiện trên trình duyệt. [QuizEditorPage.tsx](source/client/src/pages/QuizEditorPage.tsx#L463)

## 1. [P1 - CRITICAL] Trận có thể kẹt khi người chơi mất kết nối



Đã kiểm tra phòng LIVE trên MySQL. Khi một người hết giờ, chỉ người đó nhận 0 điểm cho câu vừa hết hạn và chuyển sang câu tiếp theo với đủ thời gian. Khi cả hai người chơi ngoại tuyến hết lượt cuối, trận tự kết thúc. Backend áp dụng cùng quy tắc cho SELF_PACED.

Trước đây, nếu socket đã đóng khi hết giờ, server ghi `TIMEOUT` rồi để người chơi ở trạng thái `PLAYING` mà không mở lượt mới. Với bản sửa, mỗi lượt hết giờ đều mở câu kế tiếp hoặc đánh dấu người chơi hoàn tất nếu đã hết câu. Người chơi kết nối lại nhận câu hiện tại và hạn chót đã lưu. Xem [xử lý hết giờ](source/server/src/main/java/vn/quiz/GameService.java#L131) và [khôi phục trận](source/server/src/main/java/vn/quiz/GameService.java#L216).

- [ ] Tạo trận một câu với hai người chơi. Ngắt kết nối một người trước hạn và cho người còn lại trả lời. Kiểm tra xem chủ phòng có nhận kết quả chung cuộc sau khi hết giờ hay không.
- [ ] Với trận nhiều câu, ngắt kết nối ở câu giữa rồi kết nối lại khi câu kế tiếp đang chạy. Kiểm tra thời gian hiển thị bằng thời gian còn lại của câu.

- [ ] Để người chơi ngoại tuyến qua ít nhất hai lượt đến hết trận. Xác nhận điểm giữ nguyên và chủ phòng nhận bảng xếp hạng cuối cùng.

## 2. [P2 - MAJOR] Tải lại trang giữa trận làm mất màn hình chơi

Sau F5, trang chơi hiển thị “Đang khôi phục trận…” trong lúc xác thực. Nếu người dùng đang trong trận, server gửi `GAME_RESUMED` để khôi phục vai trò, điểm, bảng xếp hạng và hạn chót của câu hiện tại. Nếu người dùng đang ở sảnh hoặc phòng chờ, trang hiển thị đường dẫn quay về. Xem [luồng xác thực](source/server/src/main/java/vn/quiz/RoomSocket.java) và [màn hình chơi](source/client/src/pages/PlayPage.tsx).

- [ ] Tải lại trang của người chơi khi câu hỏi còn thời gian. Kiểm tra câu hiện tại, điểm và thời hạn trả lời có được khôi phục đúng.
- [ ] Tải lại trang của chủ phòng trong cùng trận. Kiểm tra bảng xếp hạng có xuất hiện lại và tiếp tục nhận cập nhật.

- [ ] Tải lại sau khi đã trả lời hết câu trong lúc người khác còn chơi. Kiểm tra màn hình chờ kết quả và điểm đã ghi nhận.
- [ ] Mở trực tiếp `/play` từ sảnh và từ phòng chờ. Kiểm tra liên kết quay về sau khi server xác nhận trạng thái.

## 3. [P2 - MAJOR] Nút “Rời trận” chuyển trang dù server từ chối

Người chơi rời trận qua `LEAVE_GAME`. Server hủy lượt đang mở, giữ điểm và cập nhật tư cách thành viên trong một giao dịch. Giao diện chờ xác nhận trước khi về sảnh. Chủ phòng có thể chuyển quyền cho một thành viên đủ điều kiện hoặc xác nhận chốt điểm nếu không có ai tiếp quản.

Đã sửa lỗi xác nhận sau khi chốt trận. Server lưu phản hồi cùng giao dịch với thay đổi trạng thái. Gửi lại cùng lệnh và `requestId` trong phiên đăng nhập sẽ nhận lại phản hồi đã lưu, kể cả khi người chơi đã rời phòng. [GameExitCommand.java](source/server/src/main/java/vn/quiz/GameExitCommand.java)

- [ ] Trong lúc chơi, bấm “Rời trận” và xác nhận. Đối chiếu phản hồi WebSocket với trang đang hiển thị, sau đó thử tham gia phòng khác bằng cùng tài khoản.

- [ ] Chủ phòng chuyển quyền và rời. Người tiếp quản tiếp tục trả lời câu đang mở với thời hạn cũ.
- [ ] Khi chỉ còn khách hoặc các tài khoản khác đều ngoại tuyến, bấm “Tiếp tục trận”, rồi mở lại hộp xác nhận và chọn “Kết thúc trận”. Kiểm tra điểm đã ghi nhận, bảng xếp hạng và nút “Về sảnh”.
- [ ] Người tiếp quản ngắt kết nối trước khi xác nhận. Kiểm tra chủ phòng thấy lỗi và vẫn ở trong trận.

## 4. [P2 - MAJOR] Bốn ca kiểm thử dừng trước bước kiểm tra thời hạn

Trong lần chạy đã ghi nhận, bộ dữ liệu `FakeDb` thiếu kết quả cho truy vấn `current_streak`. Bốn ca thất bại gồm gửi đáp án trước hạn, đúng hạn, sau hạn và trường hợp lượt vừa được chốt ở nơi khác. Xem [dữ liệu kiểm thử](source/server/src/test/java/vn/quiz/GameServiceTest.java#L15) và [truy vấn trong luồng nhận đáp án](source/server/src/main/java/vn/quiz/GameService.java#L34).

**Đã xác minh lại.** Fixture hiện có `current_streak`. Cả bốn ca trên đều đạt trong lần chạy toàn bộ bộ kiểm thử. Bốn ca đang bị bỏ qua là các ca khác.

## Nộp đáp án khi kết nối bận hoặc mất phản hồi

Đã sửa lỗi khóa câu khi yêu cầu chưa gửi được. Màn hình chỉ đánh dấu đáp án đang chờ sau khi WebSocket nhận lệnh gửi. Khi gửi lại yêu cầu sau mất mạng, giao diện giữ khóa trong lúc chờ kết quả của cùng lượt. Nếu cần xác minh lại, trạng thái trận từ server quyết định câu nào còn mở. [PlayPage.tsx](source/client/src/pages/PlayPage.tsx#L325) · [backend-room-socket.ts](source/client/src/lib/backend-room-socket.ts)

Đã kiểm tra trên Edge headless với WebSocket giả lập: kết nối bận, lỗi ghi vào socket, gửi thành công, mất phản hồi rồi kết nối lại, và lỗi của lượt cũ đến sau khi đã chuyển câu.

## Kết quả đã ghi nhận khi rà soát

Trong phòng LIVE, giao diện hiển thị “Đã ghi nhận câu trả lời.” sau khi server xác nhận và “Hết giờ” nếu lượt đã quá hạn. [PlayPage.tsx](source/client/src/pages/PlayPage.tsx#L479)

Chủ phòng có thể bật hoặc tắt “Xáo thứ tự đáp án” rồi bấm “Lưu cấu hình”. Phòng chờ hiển thị giá trị đã lưu cho các thành viên. Client cũ gửi thiếu tùy chọn sẽ giữ nguyên cấu hình hiện tại. [WaitingRoom.tsx](source/client/src/pages/WaitingRoom.tsx#L66) Server dùng ID lượt để tạo thứ tự riêng cho từng người và câu, giữ nguyên thứ tự khi khôi phục lượt và chấm theo ID lựa chọn. Đã kiểm tra truy vấn trên MySQL 8 với cả hai trạng thái bật và tắt. [GameService.java](source/server/src/main/java/vn/quiz/GameService.java#L452)

Bục trực tiếp và bục chung cuộc đã hiển thị đủ ba người đầu theo thứ tự bảng điểm. Những người bằng hạng có cùng nhãn “Đồng hạng”, màu và chiều cao bục. Đã kiểm tra 14 trường hợp trên Edge với dữ liệu giả lập, gồm hạng 1, 1, 3 và bốn người đồng hạng nhất. [PlayPage.tsx](source/client/src/pages/PlayPage.tsx#L146)

| Hạng mục | Kết quả |
|---|---|
| Frontend · `npm run build` | Thành công |
| Backend · `mvn -o test` | 224 ca, gồm 220 đạt, 0 thất bại, 4 bỏ qua |
| WebSocket và MySQL 8 biệt lập | Lỗi ghi xác nhận hoàn tác trạng thái trận, phòng và lượt. Sau khi khởi động lại backend, cùng yêu cầu trả lại đúng bảng điểm hoặc xác nhận rời phòng. |
| Kiểm tra đầu cuối với nhiều trình duyệt và MySQL thật | Chưa thực hiện |
