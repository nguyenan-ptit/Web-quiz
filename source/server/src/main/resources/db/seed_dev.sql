-- =====================================================================
-- Dữ liệu mẫu để phát triển. Chỉ chạy MỘT LẦN trên database vừa tạo
-- sau khi đã chạy Flyway V1 và V2.
-- Mật khẩu mọi tài khoản thật: QuizDemo@123 (bcrypt cost 12)
-- Cách chạy với Docker Compose:
--   docker compose exec -T mysql mysql -uquiz_app -pquiz_app_secret --default-character-set=utf8mb4 quiz_app < source/server/src/main/resources/db/seed_dev.sql
-- =====================================================================

SET NAMES utf8mb4;
SET time_zone = '+00:00';

START TRANSACTION;

-- Tài khoản ------------------------------------------------------------
INSERT INTO users (id, username, email, password_hash, display_name, role, is_guest, status, created_at) VALUES
 (1, 'admin_demo', 'admin@quiz.local', '$2b$12$0iY5TmWs6RTgqV27pRv1DOpxWZBGMI.OHflqqwnnxOu93Km7vHAY.', 'Quản trị', 'ADMIN', FALSE, 'ACTIVE', '2026-11-01 08:00:00.000'),
 (2, 'vi_demo',    'vi@quiz.local',    '$2b$12$0iY5TmWs6RTgqV27pRv1DOpxWZBGMI.OHflqqwnnxOu93Km7vHAY.', 'Vĩ',       'USER',  FALSE, 'ACTIVE', '2026-11-01 08:05:00.000'),
 (3, 'an_demo',    'an@quiz.local',    '$2b$12$0iY5TmWs6RTgqV27pRv1DOpxWZBGMI.OHflqqwnnxOu93Km7vHAY.', 'An',       'USER',  FALSE, 'ACTIVE', '2026-11-01 08:10:00.000'),
 (4, 'huy_demo',   'huy@quiz.local',   '$2b$12$0iY5TmWs6RTgqV27pRv1DOpxWZBGMI.OHflqqwnnxOu93Km7vHAY.', 'Huy',      'USER',  FALSE, 'ACTIVE', '2026-11-01 08:15:00.000'),
 (5, NULL,         NULL,               NULL,                                                           'Khách 01', 'USER',  TRUE,  'ACTIVE', '2026-11-12 09:00:00.000');

-- Bộ đề ----------------------------------------------------------------
INSERT INTO quiz_sets (id, owner_id, title, description, visibility, created_at) VALUES
 (1, 2, 'Lập trình mạng cơ bản', 'TCP, WebSocket và HTTP', 'PUBLIC', '2026-11-02 10:00:00.000');

INSERT INTO questions (id, quiz_set_id, type, content, time_limit_ms, points, explanation, position) VALUES
 (1, 1, 'SINGLE',
  'Giao thức nào ở tầng giao vận bảo đảm truyền tin cậy và đúng thứ tự?',
  NULL, 100, 'TCP dùng số thứ tự, báo nhận và truyền lại.', 1),
 (2, 1, 'MULTIPLE',
  'Những phát biểu nào đúng về WebSocket?',
  NULL, 100, 'WebSocket bắt tay bằng HTTP Upgrade rồi giữ một kết nối TCP hai chiều.', 2),
 (3, 1, 'TRUE_FALSE',
  'HTTP là giao thức không trạng thái (stateless).',
  20000, 100, 'Mỗi yêu cầu HTTP độc lập; trạng thái được giữ bằng cookie hoặc token.', 3);

INSERT INTO choices (id, question_id, content, position, is_correct) VALUES
 (1, 1, 'TCP',  1, TRUE),
 (2, 1, 'UDP',  2, FALSE),
 (3, 1, 'IP',   3, FALSE),
 (4, 1, 'ICMP', 4, FALSE),
 (5, 2, 'Bắt tay ban đầu bằng yêu cầu HTTP Upgrade', 1, TRUE),
 (6, 2, 'Server có thể chủ động gửi dữ liệu cho client', 2, TRUE),
 (7, 2, 'Chạy trên UDP', 3, FALSE),
 (8, 2, 'Mỗi tin nhắn phải mở một kết nối mới', 4, FALSE),
 (9, 3, 'Đúng', 1, TRUE),
 (10, 3, 'Sai', 2, FALSE);

-- Phòng QUIZ01: đã chơi một trận, hiện đã đóng --------------------------
INSERT INTO rooms (id, room_code, title, host_user_id, quiz_set_id, visibility, max_players, mode,
                   question_time_ms, shuffle_questions, shuffle_choices, streak_bonus,
                   status, created_at, closed_at) VALUES
 ('7b1e0c52-1a2b-4c3d-8e4f-000000000001', 'QUIZ01', 'Ôn tập giữa kỳ', 2, 1, 'PUBLIC', 20, 'SELF_PACED',
  30000, FALSE, FALSE, FALSE, 'CLOSED', '2026-11-10 12:55:00.000', '2026-11-10 13:05:00.000');

INSERT INTO room_members (room_id, user_id, display_name, normalized_name, status, joined_at, left_at) VALUES
 ('7b1e0c52-1a2b-4c3d-8e4f-000000000001', 2, 'Vĩ', 'vĩ', 'LEFT', '2026-11-10 12:55:00.000', '2026-11-10 13:05:00.000'),
 ('7b1e0c52-1a2b-4c3d-8e4f-000000000001', 3, 'An', 'an', 'LEFT', '2026-11-10 12:57:00.000', '2026-11-10 13:05:00.000');

INSERT INTO room_messages (room_id, user_id, content, sent_at) VALUES
 ('7b1e0c52-1a2b-4c3d-8e4f-000000000001', 3, 'Sẵn sàng rồi!', '2026-11-10 12:58:00.000'),
 ('7b1e0c52-1a2b-4c3d-8e4f-000000000001', 2, 'Bắt đầu nhé', '2026-11-10 12:59:30.000');

INSERT INTO games (id, room_id, quiz_set_id, quiz_title_snapshot, mode, question_time_ms,
                   shuffle_questions, shuffle_choices, streak_bonus, question_count,
                   status, started_by, started_at, ended_at) VALUES
 ('3f9a6d10-5b2c-4e7f-9a10-000000000001', '7b1e0c52-1a2b-4c3d-8e4f-000000000001', 1,
  'Lập trình mạng cơ bản', 'SELF_PACED', 30000, FALSE, FALSE, FALSE, 3,
  'FINISHED', 2, '2026-11-10 13:00:00.000', '2026-11-10 13:00:35.000');

INSERT INTO game_questions (id, game_id, source_question_id, type, content_snapshot,
                            time_limit_ms, points, explanation, position)
SELECT q.id, '3f9a6d10-5b2c-4e7f-9a10-000000000001', q.id, q.type, q.content,
       COALESCE(q.time_limit_ms, 30000), q.points, q.explanation, q.position
FROM questions q WHERE q.quiz_set_id = 1 AND q.deleted_at IS NULL;

INSERT INTO game_choices (id, game_question_id, content_snapshot, position, is_correct)
SELECT c.id, c.question_id, c.content, c.position, c.is_correct
FROM choices c JOIN questions q ON q.id = c.question_id WHERE q.quiz_set_id = 1;

INSERT INTO game_players (id, game_id, user_id, display_name_snapshot, status, shuffle_seed,
                          total_score, correct_count, current_streak, best_streak, final_rank,
                          joined_at, completed_at) VALUES
 (1, '3f9a6d10-5b2c-4e7f-9a10-000000000001', 2, 'Vĩ', 'COMPLETED', 918273645, 149, 2, 0, 2, 1,
  '2026-11-10 12:55:00.000', '2026-11-10 13:00:35.000'),
 (2, '3f9a6d10-5b2c-4e7f-9a10-000000000001', 3, 'An', 'COMPLETED', 564738291, 130, 2, 1, 1, 2,
  '2026-11-10 12:57:00.000', '2026-11-10 13:00:24.000');

-- Vĩ: câu 1 đúng sau 5 s (83), câu 2 đúng sau 10 s (66), câu 3 hết giờ (0) → 149
-- An: câu 1 đúng sau 15 s (50), câu 2 sai (0), câu 3 đúng sau 4 s trên 20 s (80) → 130
INSERT INTO player_rounds (id, game_id, game_player_id, game_question_id, status,
                           started_at, deadline_at, answered_at, closed_at, score) VALUES
 ('a0000000-0000-4000-8000-000000000101', '3f9a6d10-5b2c-4e7f-9a10-000000000001', 1, 1, 'CORRECT',
  '2026-11-10 13:00:00.000', '2026-11-10 13:00:30.000', '2026-11-10 13:00:05.000', '2026-11-10 13:00:05.000', 83),
 ('a0000000-0000-4000-8000-000000000102', '3f9a6d10-5b2c-4e7f-9a10-000000000001', 1, 2, 'CORRECT',
  '2026-11-10 13:00:05.000', '2026-11-10 13:00:35.000', '2026-11-10 13:00:15.000', '2026-11-10 13:00:15.000', 66),
 ('a0000000-0000-4000-8000-000000000103', '3f9a6d10-5b2c-4e7f-9a10-000000000001', 1, 3, 'TIMEOUT',
  '2026-11-10 13:00:15.000', '2026-11-10 13:00:35.000', NULL,                      '2026-11-10 13:00:35.000', 0),
 ('a0000000-0000-4000-8000-000000000201', '3f9a6d10-5b2c-4e7f-9a10-000000000001', 2, 1, 'CORRECT',
  '2026-11-10 13:00:00.000', '2026-11-10 13:00:30.000', '2026-11-10 13:00:15.000', '2026-11-10 13:00:15.000', 50),
 ('a0000000-0000-4000-8000-000000000202', '3f9a6d10-5b2c-4e7f-9a10-000000000001', 2, 2, 'WRONG',
  '2026-11-10 13:00:15.000', '2026-11-10 13:00:45.000', '2026-11-10 13:00:20.000', '2026-11-10 13:00:20.000', 0),
 ('a0000000-0000-4000-8000-000000000203', '3f9a6d10-5b2c-4e7f-9a10-000000000001', 2, 3, 'CORRECT',
  '2026-11-10 13:00:20.000', '2026-11-10 13:00:40.000', '2026-11-10 13:00:24.000', '2026-11-10 13:00:24.000', 80);

INSERT INTO round_choices (round_id, game_question_id, game_choice_id) VALUES
 ('a0000000-0000-4000-8000-000000000101', 1, 1),
 ('a0000000-0000-4000-8000-000000000102', 2, 5),
 ('a0000000-0000-4000-8000-000000000102', 2, 6),
 ('a0000000-0000-4000-8000-000000000201', 1, 1),
 ('a0000000-0000-4000-8000-000000000202', 2, 5),
 ('a0000000-0000-4000-8000-000000000202', 2, 7),
 ('a0000000-0000-4000-8000-000000000203', 3, 9);

-- Phòng QUIZ02: đang chờ, Huy là chủ phòng, khách đã vào ---------------
INSERT INTO rooms (id, room_code, title, host_user_id, quiz_set_id, visibility, max_players, mode,
                   question_time_ms, status, created_at) VALUES
 ('7b1e0c52-1a2b-4c3d-8e4f-000000000002', 'QUIZ02', 'Luyện tập buổi tối', 4, 1, 'PUBLIC', 10, 'LIVE',
  20000, 'WAITING', '2026-11-12 09:00:00.000');

INSERT INTO room_members (room_id, user_id, display_name, normalized_name, status, joined_at) VALUES
 ('7b1e0c52-1a2b-4c3d-8e4f-000000000002', 4, 'Huy',      'huy',      'JOINED', '2026-11-12 09:00:00.000'),
 ('7b1e0c52-1a2b-4c3d-8e4f-000000000002', 5, 'Khách 01', 'khách 01', 'JOINED', '2026-11-12 09:01:00.000');

COMMIT;

ALTER TABLE users          AUTO_INCREMENT = 100;
ALTER TABLE quiz_sets      AUTO_INCREMENT = 100;
ALTER TABLE questions      AUTO_INCREMENT = 100;
ALTER TABLE choices        AUTO_INCREMENT = 100;
ALTER TABLE game_questions AUTO_INCREMENT = 100;
ALTER TABLE game_choices   AUTO_INCREMENT = 100;
ALTER TABLE game_players   AUTO_INCREMENT = 100;
