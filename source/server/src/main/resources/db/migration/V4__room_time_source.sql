-- Nguồn thời gian mỗi câu: FALSE = câu có thời gian riêng thì dùng thời gian đó (câu để trống dùng của phòng);
-- TRUE = mọi câu dùng question_time_ms của phòng, bỏ qua thời gian riêng trong bộ đề.
ALTER TABLE rooms
  ADD COLUMN use_room_time BOOLEAN NOT NULL DEFAULT FALSE AFTER question_time_ms;
