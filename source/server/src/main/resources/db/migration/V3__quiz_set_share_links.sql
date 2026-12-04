-- Mã chia sẻ bộ đề: ai có mã (hoặc liên kết chứa mã) thì xem tóm tắt và sao chép được, kể cả bộ đề riêng tư.
ALTER TABLE quiz_sets
  ADD COLUMN share_code CHAR(8) CHARACTER SET ascii COLLATE ascii_bin NULL
      COMMENT '8 ký tự A-Z, 2-9 (bỏ 0/O/1/I); NULL = chưa bật chia sẻ' AFTER visibility,
  ADD UNIQUE KEY uk_quiz_sets_share (share_code);
