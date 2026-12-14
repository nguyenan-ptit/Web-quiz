# Hướng dẫn chạy Web Quiz trên Windows

Hướng dẫn này dùng backend Spring Boot thật và lưu dữ liệu vào MySQL. Chạy backend và frontend trong hai cửa sổ PowerShell riêng. Các lệnh dưới đây dùng thư mục `D:\Web-quiz`.

## 1. Chuẩn bị MySQL và `.env`

Cần JDK 17 trở lên, Maven, Node.js có npm và MySQL 8.0. Nếu MySQL được cài dưới dạng dịch vụ Windows, kiểm tra bằng `Get-Service MYSQL80`. Nếu dịch vụ đang dừng, mở PowerShell bằng quyền quản trị và chạy `Start-Service MYSQL80`.

Nếu chưa có database cho bản `main`, chạy trong MySQL Workbench bằng tài khoản có quyền tạo database.

```sql
CREATE DATABASE IF NOT EXISTS quiz_app_main CHARACTER SET utf8mb4;
```

Mở file `.env` ở thư mục gốc. Nếu chưa có, sao chép `.env.example` thành `.env`. Sửa các dòng tương ứng và giữ thông tin đăng nhập MySQL của bạn. Tài khoản trong `DB_USER` cần có quyền trên `quiz_app_main` để Flyway tạo và cập nhật bảng.

```dotenv
DB_URL=jdbc:mysql://localhost:3306/quiz_app_main?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8
SERVER_PORT=8080
QUIZ_ORIGINS=http://localhost:5173,http://127.0.0.1:4173,https://quiz.testdemo.id.vn
BACKEND_URL=http://localhost:8080
VITE_MOCK_MODE=false
```

`DB_USER` và `DB_PASSWORD` là tài khoản **MySQL**. Tài khoản đăng nhập vào Web Quiz được tạo trên trang **Đăng ký**. `QUIZ_ORIGINS` nhận các địa chỉ cách nhau bằng dấu phẩy và không có dấu `/` ở cuối. Giữ `.env` ở máy và dùng `.env.example` khi chia sẻ mẫu cấu hình.

## 2. Chạy backend

Trong PowerShell thứ nhất:

```powershell
Set-Location D:\Web-quiz
mvn.cmd -f source/server/pom.xml spring-boot:run
```

Đợi `Started QuizApplication`. Flyway tự áp dụng các migration trong `source/server/src/main/resources/db/migration`. Với database mới, bạn có thể đăng ký tài khoản trên web rồi tạo bộ đề có câu hỏi để test.

## 3. Chạy frontend để phát triển

Trong PowerShell thứ hai:

```powershell
Set-Location D:\Web-quiz\source\client
npm.cmd ci
npm.cmd run dev -- --strictPort
```

Chạy `npm.cmd ci` khi mới lấy repo hoặc khi lockfile thay đổi. Mở [http://localhost:5173](http://localhost:5173). Vite chuyển `/api` và `/ws` tới Spring Boot ở cổng `8080`.

## 4. Chạy qua tên miền Cloudflare

Giữ backend và MySQL chạy. Mở PowerShell tại `D:\Web-quiz\source\client`, build rồi bật bản preview trên cổng `4173`.

```powershell
npm.cmd run build
npm.cmd run preview -- --host 127.0.0.1 --port 4173 --strictPort
```

Trong Cloudflare Tunnel đang kết nối trên máy này, thêm một **Published application** có hostname `quiz.testdemo.id.vn` và service `http://127.0.0.1:4173`. Giữ các route IoT hiện có. Dự án đã cho phép hostname này trong `preview.allowedHosts`. Cùng một route phục vụ giao diện, `/api` và `/ws`. [Hướng dẫn thêm route của Cloudflare](https://developers.cloudflare.com/cloudflare-one/networks/routes/add-routes/)

Mở [https://quiz.testdemo.id.vn](https://quiz.testdemo.id.vn) và đăng nhập. Thử tạo phòng, dùng một tài khoản khác hoặc chế độ khách để vào bằng mã phòng, rồi bắt đầu trận. Backend, MySQL, preview và tunnel cần tiếp tục chạy trong lúc demo. Build lại frontend sau khi đổi mã giao diện hoặc `VITE_MOCK_MODE`. Khởi động lại backend sau khi đổi `QUIZ_ORIGINS` hoặc `DB_URL`.

## 5. Kiểm tra khi gặp lỗi

| Triệu chứng | Cách kiểm tra |
|---|---|
| Backend thoát khi khởi động | Tìm lỗi gốc phía trên dòng `BUILD FAILURE`. Kiểm tra MySQL đang chạy và `DB_URL`, `DB_USER`, `DB_PASSWORD` đúng. |
| Flyway báo trùng migration sau khi đổi nhánh | Dừng backend rồi chạy `mvn.cmd -f source/server/pom.xml clean spring-boot:run` từ thư mục gốc để dọn bản build cũ. |
| Flyway báo `Migration checksum mismatch` | Kiểm tra `flyway_schema_history` và `DB_URL`. Nếu database đã chạy bộ migration khác, tạo database riêng cho nhánh hiện tại để giữ dữ liệu cũ. |
| Trang qua tunnel báo `Blocked request. This host ... is not allowed` | Thêm hostname vào `preview.allowedHosts` trong `source/client/vite.config.ts` rồi khởi động lại preview. |
| Trang tải được nhưng báo **Mất kết nối** | Mở **F12 → Network → WS** và xem `/ws`. Nếu là `403`, kiểm tra địa chỉ HTTPS trong `QUIZ_ORIGINS` rồi khởi động lại backend. Kết nối thành công trả `101 Switching Protocols`. |
| `.env` đã sửa nhưng backend vẫn dùng giá trị cũ | Mở PowerShell mới trước khi chạy lại. Biến `$env:DB_URL` hoặc `$env:QUIZ_ORIGINS` đã đặt trong terminal cũ có thể ghi đè file. |
