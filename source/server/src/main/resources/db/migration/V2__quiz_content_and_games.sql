-- Quiz content, room chat, and game/result tables, canonical schema; safe to resume interrupted MySQL DDL.
SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------
-- 2. NỘI DUNG (phần còn lại sau quiz_sets trong V1)
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS questions (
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

CREATE TABLE IF NOT EXISTS choices (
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

-- ---------------------------------------------------------------------
-- 3. PHÒNG (chat phòng chờ)
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS room_messages (
  id        BIGINT        NOT NULL AUTO_INCREMENT,
  room_id   CHAR(36)      CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  user_id   BIGINT        NOT NULL,
  content   VARCHAR(300)  NOT NULL,
  sent_at   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_messages_room (room_id, sent_at),
  KEY idx_messages_user (user_id),
  CONSTRAINT fk_messages_room FOREIGN KEY (room_id) REFERENCES rooms (id),
  CONSTRAINT fk_messages_user FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT ck_messages_content CHECK (CHAR_LENGTH(TRIM(content)) > 0)
) ENGINE=InnoDB COMMENT='Chat trong phòng chờ';

-- ---------------------------------------------------------------------
-- 4. TRẬN VÀ KẾT QUẢ
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS games (
  id                   CHAR(36)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  room_id              CHAR(36)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  quiz_set_id          BIGINT       NOT NULL,
  quiz_title_snapshot  VARCHAR(200) NOT NULL,
  mode                 ENUM('SELF_PACED','LIVE') NOT NULL,
  question_time_ms     INT          NOT NULL COMMENT 'Thời gian mặc định của phòng lúc bắt đầu',
  shuffle_questions    BOOLEAN      NOT NULL,
  shuffle_choices      BOOLEAN      NOT NULL,
  streak_bonus         BOOLEAN      NOT NULL,
  question_count       INT          NOT NULL,
  status               ENUM('RUNNING','FINISHED','CANCELLED') NOT NULL DEFAULT 'RUNNING',
  started_by           BIGINT       NOT NULL,
  started_at           DATETIME(3)  NOT NULL,
  ended_at             DATETIME(3)  NULL,
  cancel_reason        VARCHAR(100) NULL,
  running_room_id      CHAR(36) CHARACTER SET ascii COLLATE ascii_bin
                       GENERATED ALWAYS AS (IF(status = 'RUNNING', room_id, NULL)) STORED,
  PRIMARY KEY (id),
  UNIQUE KEY uk_games_one_running (running_room_id),
  KEY idx_games_room (room_id, started_at),
  KEY idx_games_quiz_set (quiz_set_id),
  KEY idx_games_started_by (started_by),
  CONSTRAINT fk_games_room       FOREIGN KEY (room_id)     REFERENCES rooms (id),
  CONSTRAINT fk_games_quiz_set   FOREIGN KEY (quiz_set_id) REFERENCES quiz_sets (id),
  CONSTRAINT fk_games_started_by FOREIGN KEY (started_by)  REFERENCES users (id),
  CONSTRAINT ck_games_count   CHECK (question_count > 0),
  CONSTRAINT ck_games_time    CHECK (question_time_ms BETWEEN 5000 AND 300000),
  CONSTRAINT ck_games_ended   CHECK ((status = 'RUNNING') = (ended_at IS NULL)),
  CONSTRAINT ck_games_order   CHECK (ended_at IS NULL OR ended_at >= started_at),
  CONSTRAINT ck_games_cancel  CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL))
) ENGINE=InnoDB COMMENT='Một lần chơi; cấu hình được chép từ phòng lúc bắt đầu';

CREATE TABLE IF NOT EXISTS game_questions (
  id                  BIGINT        NOT NULL AUTO_INCREMENT,
  game_id             CHAR(36)      CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  source_question_id  BIGINT        NOT NULL,
  type                ENUM('SINGLE','MULTIPLE','TRUE_FALSE') NOT NULL,
  content_snapshot    TEXT          NOT NULL,
  image_url           VARCHAR(500)  NULL,
  time_limit_ms       INT           NOT NULL COMMENT 'Đã chốt: thời gian riêng của câu hoặc của phòng',
  points              INT           NOT NULL,
  explanation         TEXT          NULL,
  position            INT           NOT NULL COMMENT 'Thứ tự gốc 1..N',
  PRIMARY KEY (id),
  UNIQUE KEY uk_gq_position (game_id, position),
  UNIQUE KEY uk_gq_source   (game_id, source_question_id),
  UNIQUE KEY uk_gq_id_game  (id, game_id),
  KEY idx_gq_source (source_question_id),
  CONSTRAINT fk_gq_game   FOREIGN KEY (game_id)            REFERENCES games (id),
  CONSTRAINT fk_gq_source FOREIGN KEY (source_question_id) REFERENCES questions (id),
  CONSTRAINT ck_gq_time     CHECK (time_limit_ms BETWEEN 5000 AND 300000),
  CONSTRAINT ck_gq_points   CHECK (points BETWEEN 10 AND 1000),
  CONSTRAINT ck_gq_position CHECK (position > 0)
) ENGINE=InnoDB COMMENT='Bản chụp câu hỏi lúc bắt đầu trận';

CREATE TABLE IF NOT EXISTS game_choices (
  id                BIGINT   NOT NULL AUTO_INCREMENT,
  game_question_id  BIGINT   NOT NULL,
  content_snapshot  TEXT     NOT NULL,
  position          TINYINT  NOT NULL,
  is_correct        BOOLEAN  NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_gc_position (game_question_id, position),
  UNIQUE KEY uk_gc_id_q     (id, game_question_id),
  CONSTRAINT fk_gc_question FOREIGN KEY (game_question_id) REFERENCES game_questions (id),
  CONSTRAINT ck_gc_position CHECK (position BETWEEN 1 AND 6)
) ENGINE=InnoDB COMMENT='Bản chụp lựa chọn; choiceIds trong SUBMIT_ANSWER là id của bảng này';

CREATE TABLE IF NOT EXISTS game_players (
  id                     BIGINT       NOT NULL AUTO_INCREMENT,
  game_id                CHAR(36)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  user_id                BIGINT       NOT NULL,
  display_name_snapshot  VARCHAR(50)  NOT NULL,
  status                 ENUM('PLAYING','DISCONNECTED','COMPLETED','LEFT') NOT NULL DEFAULT 'PLAYING',
  shuffle_seed           BIGINT       NOT NULL COMMENT 'Sinh thứ tự câu và lựa chọn riêng',
  total_score            INT          NOT NULL DEFAULT 0,
  correct_count          INT          NOT NULL DEFAULT 0,
  current_streak         INT          NOT NULL DEFAULT 0,
  best_streak            INT          NOT NULL DEFAULT 0,
  final_rank             INT          NULL COMMENT 'NULL khi trận chưa kết thúc',
  joined_at              DATETIME(3)  NOT NULL,
  disconnected_at        DATETIME(3)  NULL COMMENT 'Có giá trị khi đang chờ kết nối lại',
  completed_at           DATETIME(3)  NULL,
  left_at                DATETIME(3)  NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_gp_game_user (game_id, user_id),
  UNIQUE KEY uk_gp_id_game   (id, game_id),
  KEY idx_gp_user (user_id, game_id),
  CONSTRAINT fk_gp_game FOREIGN KEY (game_id) REFERENCES games (id),
  CONSTRAINT fk_gp_user FOREIGN KEY (user_id) REFERENCES users (id),
  CONSTRAINT ck_gp_counters   CHECK (total_score >= 0 AND correct_count >= 0
                                     AND current_streak >= 0 AND best_streak >= current_streak),
  CONSTRAINT ck_gp_rank       CHECK (final_rank IS NULL OR final_rank >= 1),
  CONSTRAINT ck_gp_disconnect CHECK ((status = 'DISCONNECTED') = (disconnected_at IS NOT NULL)),
  CONSTRAINT ck_gp_completed  CHECK ((status = 'COMPLETED') = (completed_at IS NOT NULL)),
  CONSTRAINT ck_gp_left       CHECK ((status = 'LEFT') = (left_at IS NOT NULL))
) ENGINE=InnoDB COMMENT='Người tham gia một trận';

CREATE TABLE IF NOT EXISTS player_rounds (
  id                CHAR(36)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '= roundId',
  game_id           CHAR(36)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  game_player_id    BIGINT       NOT NULL,
  game_question_id  BIGINT       NOT NULL,
  status            ENUM('ACTIVE','CORRECT','WRONG','TIMEOUT','CANCELLED') NOT NULL DEFAULT 'ACTIVE',
  started_at        DATETIME(3)  NOT NULL,
  deadline_at       DATETIME(3)  NOT NULL,
  answered_at       DATETIME(3)  NULL COMMENT 'Lúc server nhận đáp án',
  closed_at         DATETIME(3)  NULL COMMENT 'Lúc lượt được chốt hoặc hủy',
  score             INT          NOT NULL DEFAULT 0 COMMENT 'Điểm theo thời gian',
  bonus             INT          NOT NULL DEFAULT 0 COMMENT 'Thưởng chuỗi',
  cancel_reason     VARCHAR(50)  NULL,
  active_slot       TINYINT GENERATED ALWAYS AS (IF(status = 'ACTIVE', 1, NULL)) STORED,
  PRIMARY KEY (id),
  UNIQUE KEY uk_pr_once       (game_player_id, game_question_id),
  UNIQUE KEY uk_pr_one_active (game_player_id, active_slot),
  UNIQUE KEY uk_pr_id_q       (id, game_question_id),
  KEY idx_pr_player_game   (game_player_id, game_id),
  KEY idx_pr_question_game (game_question_id, game_id),
  KEY idx_pr_open (game_id, status, deadline_at),
  CONSTRAINT fk_pr_player   FOREIGN KEY (game_player_id, game_id)
                            REFERENCES game_players (id, game_id),
  CONSTRAINT fk_pr_question FOREIGN KEY (game_question_id, game_id)
                            REFERENCES game_questions (id, game_id),
  CONSTRAINT ck_pr_deadline CHECK (deadline_at > started_at),
  CONSTRAINT ck_pr_closed   CHECK ((status = 'ACTIVE') = (closed_at IS NULL)),
  CONSTRAINT ck_pr_answered CHECK ((status IN ('CORRECT','WRONG')) = (answered_at IS NOT NULL)),
  CONSTRAINT ck_pr_in_time  CHECK (answered_at IS NULL
                                   OR (answered_at >= started_at AND answered_at < deadline_at)),
  CONSTRAINT ck_pr_score    CHECK ((status = 'CORRECT' AND score BETWEEN 1 AND 1000 AND bonus BETWEEN 0 AND 50)
                                   OR (status <> 'CORRECT' AND score = 0 AND bonus = 0)),
  CONSTRAINT ck_pr_cancel   CHECK ((status = 'CANCELLED') = (cancel_reason IS NOT NULL))
) ENGINE=InnoDB COMMENT='Một lượt câu của một người: thời hạn riêng và kết quả';

CREATE TABLE IF NOT EXISTS round_choices (
  round_id          CHAR(36)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  game_question_id  BIGINT    NOT NULL COMMENT 'Bảo đảm lựa chọn thuộc đúng câu của lượt',
  game_choice_id    BIGINT    NOT NULL,
  PRIMARY KEY (round_id, game_choice_id),
  KEY idx_rc_round  (round_id, game_question_id),
  KEY idx_rc_choice (game_choice_id, game_question_id),
  CONSTRAINT fk_rc_round  FOREIGN KEY (round_id, game_question_id)
                          REFERENCES player_rounds (id, game_question_id),
  CONSTRAINT fk_rc_choice FOREIGN KEY (game_choice_id, game_question_id)
                          REFERENCES game_choices (id, game_question_id)
) ENGINE=InnoDB COMMENT='Các lựa chọn người chơi đã gửi trong một lượt';
