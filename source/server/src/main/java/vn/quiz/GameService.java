package vn.quiz;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import static vn.quiz.Problem.require;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

@Service
public class GameService {
    final JdbcTemplate db;

    public GameService(JdbcTemplate db) {
        this.db = db;
    }

    public void submitAnswer(String roundId, long userId, List<Long> choiceIds, long receivedAt){
        var rounds = db.queryForList("select game_player_id, game_question_id, status, TIMESTAMPDIFF\n" +
                "(MICROSECOND, '1970-01-01 00:00:00', deadline_at) DIV 1000 AS deadline_ms from player_rounds where id = ?", roundId);
        require(!rounds.isEmpty(), "ROUND_NOT_ACTIVE", "Không tìm thấy lượt trả lời. ");
        Map<String, Object> round = rounds.get(0);
        long gamePlayerId = ((Number)round.get("game_player_id")).longValue();

        long ownerUserId = db.queryForObject("select user_id from game_players where id = ?", Long.class, gamePlayerId);
        require(ownerUserId == userId, "FORBIDDEN", "Lượt trả lời này không thuộc về bạn. ");
        require("ACTIVE".equals(round.get("status")), "ROUND_NOT_ACTIVE", "Lượt trả lời đã được chốt. ");
        long deadlineMs = ((Number)round.get("deadline_ms")).longValue();
        if(receivedAt >= deadlineMs){
            LocalDateTime closedAt = LocalDateTime.now(ZoneOffset.UTC);
            int update = db.update("update player_rounds set status = 'TIMEOUT', closed_at = ? where id = ? AND status = 'ACTIVE'", closedAt, roundId);
            require(update == 1, "ROUND_NOT_ACTIVE", "Lượt trả lời đã được chốt.");
            return;
        }
        long gameQuestionId = ((Number)round.get("game_question_id")).longValue();
        List<Map<String, Object>> gameChoices = db.queryForList("select id, is_correct from game_choices where game_question_id = ?", gameQuestionId);
        for(Map<String, Object> choices : gameChoices){
            long choiceId = ((Number) choices.get("id")).longValue();
        }
    }
}
