CREATE TABLE questions (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  quiz_set_id    BIGINT       NOT NULL,
  type           ENUM('SINGLE','MULTIPLE','TRUE_FALSE') NOT NULL DEFAULT 'SINGLE',
  content        TEXT         NOT NULL,
  image_url      VARCHAR(500) NULL,
  time_limit_ms  INT          NULL COMMENT 'NULL = dùng thời gian của phòng',
  points         INT          NOT NULL DEFAULT 100 COMMENT 'Điểm tối đa P',
  explanation    TEXT         NULL COMMENT 'Lời giải thích hiện sau khi chốt câu',
  position       INT          NOT NULL,
  deleted_at     DATETIME(3)  NULL,
  created_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at     DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_questions_set (quiz_set_id, deleted_at, position),
  CONSTRAINT fk_questions_set FOREIGN KEY (quiz_set_id) REFERENCES quiz_sets (id),
  CONSTRAINT ck_questions_content  CHECK (CHAR_LENGTH(TRIM(content)) > 0),
  CONSTRAINT ck_questions_time     CHECK (time_limit_ms IS NULL OR time_limit_ms BETWEEN 5000 AND 300000),
  CONSTRAINT ck_questions_points   CHECK (points BETWEEN 10 AND 1000),
  CONSTRAINT ck_questions_position CHECK (position > 0)
) ENGINE=InnoDB COMMENT='Câu hỏi gốc, xóa mềm';

CREATE TABLE choices (
  id           BIGINT    NOT NULL AUTO_INCREMENT,
  question_id  BIGINT    NOT NULL,
  content      TEXT      NOT NULL,
  position     TINYINT   NOT NULL COMMENT '1..6',
  is_correct   BOOLEAN   NOT NULL DEFAULT FALSE,
  PRIMARY KEY (id),
  UNIQUE KEY uk_choices_position (question_id, position),
  CONSTRAINT fk_choices_question FOREIGN KEY (question_id) REFERENCES questions (id) ON DELETE CASCADE,
  CONSTRAINT ck_choices_content  CHECK (CHAR_LENGTH(TRIM(content)) > 0),
  CONSTRAINT ck_choices_position CHECK (position BETWEEN 1 AND 6)
) ENGINE=InnoDB COMMENT='Lựa chọn của câu gốc; số đáp án đúng do server kiểm tra theo loại câu';
