package vn.quiz;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import static vn.quiz.Problem.require;

@Service
public class GameHistoryService {
  public record GameHistoryItemDto(
      String id,
      String roomCode,
      String roomTitle,
      String quizTitle,
      String mode,
      String status,
      String startedAt,
      String endedAt,
      int playerCount,
      int questionCount,
      String hostName,
      Integer myRank,
      Integer myScore) {}

  public record GameChoiceDto(long id, String content, int position, boolean isCorrect) {}

  public record GameQuestionDto(
      long id,
      Long sourceQuestionId,
      String type,
      String content,
      String imageUrl,
      int timeLimitMs,
      int points,
      String explanation,
      int position,
      List<GameChoiceDto> choices) {}

  public record GamePlayerDto(
      long id,
      long userId,
      String displayName,
      String status,
      long shuffleSeed,
      int totalScore,
      int correctCount,
      int currentStreak,
      int bestStreak,
      Integer finalRank,
      String completedAt) {}

  public record PlayerRoundDto(
      String id,
      long gamePlayerId,
      long gameQuestionId,
      String status,
      String startedAt,
      String deadlineAt,
      String answeredAt,
      int score,
      int bonus,
      List<Long> choiceIds) {}

  public record GameDetailDto(
      String id,
      String roomId,
      String roomCode,
      String roomTitle,
      long quizSetId,
      String quizTitleSnapshot,
      String mode,
      int questionTimeMs,
      boolean shuffleQuestions,
      boolean shuffleChoices,
      boolean streakBonus,
      String status,
      long startedBy,
      String startedAt,
      String endedAt,
      String cancelReason,
      List<GameQuestionDto> questions,
      List<GamePlayerDto> players,
      List<PlayerRoundDto> rounds) {}

  public record MyResultDto(
      String gameId,
      String quizTitleSnapshot,
      String status,
      String startedAt,
      String endedAt,
      int playerCount,
      GamePlayerDto player,
      List<GameQuestionDto> questions,
      List<PlayerRoundDto> rounds) {}

  public record GlobalLeaderboardEntryDto(
      long userId,
      String displayName,
      int gamesPlayed,
      int wins,
      int totalScore,
      double correctRate) {}

  private final JdbcTemplate db;

  GameHistoryService(JdbcTemplate db) {
    this.db = db;
  }

  private static String iso(Object v) {
    if (v == null) return null;
    if (v instanceof Timestamp ts) return ts.toInstant().toString();
    if (v instanceof LocalDateTime ldt) return ldt.toInstant(ZoneOffset.UTC).toString();
    return v.toString();
  }

  private static Integer nullableInt(Object v) {
    return v == null ? null : ((Number) v).intValue();
  }

  public List<GameHistoryItemDto> list(AuthService.Identity actor, String role) {
    require(!actor.isGuest(), "FORBIDDEN", "Khách không dùng được chức năng này.");
    String r = role == null ? "player" : role.trim().toLowerCase(Locale.ROOT);
    require("player".equals(r) || "host".equals(r), "BAD_REQUEST", "Tham số role phải là player hoặc host.");

    String filter = "host".equals(r)
        ? "g.started_by = ?"
        : "EXISTS (SELECT 1 FROM game_players x WHERE x.game_id = g.id AND x.user_id = ?)";

    String sql = """
        SELECT g.id, rm.room_code, rm.title AS room_title, g.quiz_title_snapshot,
               g.mode, g.status, g.started_at, g.ended_at, g.question_count,
               host.display_name AS host_name,
               (SELECT COUNT(*) FROM game_players cnt WHERE cnt.game_id = g.id) AS player_count,
               me.final_rank AS my_rank,
               me.total_score AS my_score
        FROM games g
        JOIN rooms rm ON rm.id = g.room_id
        JOIN users host ON host.id = g.started_by
        LEFT JOIN game_players me ON me.game_id = g.id AND me.user_id = ?
        WHERE g.status <> 'RUNNING' AND""" + " " + filter + " ORDER BY g.started_at DESC";

    return db.query(sql, (rs, n) -> new GameHistoryItemDto(
        rs.getString("id"),
        rs.getString("room_code"),
        rs.getString("room_title"),
        rs.getString("quiz_title_snapshot"),
        rs.getString("mode"),
        rs.getString("status"),
        iso(rs.getTimestamp("started_at")),
        iso(rs.getTimestamp("ended_at")),
        rs.getInt("player_count"),
        rs.getInt("question_count"),
        rs.getString("host_name"),
        rs.getObject("my_rank") == null ? null : rs.getInt("my_rank"),
        rs.getObject("my_score") == null ? null : rs.getInt("my_score")),
        actor.userId(), actor.userId());
  }

  public GameDetailDto getDetail(AuthService.Identity actor, String gameId) {
    var rows = db.queryForList("""
        SELECT g.id, g.room_id, rm.room_code, rm.title AS room_title, g.quiz_set_id,
               g.quiz_title_snapshot, g.mode, g.question_time_ms, g.shuffle_questions,
               g.shuffle_choices, g.streak_bonus, g.status, g.started_by,
               g.started_at, g.ended_at, g.cancel_reason
        FROM games g
        JOIN rooms rm ON rm.id = g.room_id
        WHERE g.id = ?
        """, gameId);
    require(!rows.isEmpty(), "NOT_FOUND", "Không tìm thấy trận.");
    var g = rows.get(0);
    long startedBy = ((Number) g.get("started_by")).longValue();
    String status = (String) g.get("status");
    boolean revealAnswers = !"RUNNING".equals(status);

    List<GamePlayerDto> players = db.query("""
        SELECT id, user_id, display_name_snapshot, status, shuffle_seed,
               total_score, correct_count, current_streak, best_streak,
               final_rank, completed_at
        FROM game_players
        WHERE game_id = ?
        ORDER BY COALESCE(final_rank, 999999), total_score DESC, id ASC
        """, (rs, n) -> new GamePlayerDto(
        rs.getLong("id"),
        rs.getLong("user_id"),
        rs.getString("display_name_snapshot"),
        rs.getString("status"),
        rs.getLong("shuffle_seed"),
        rs.getInt("total_score"),
        rs.getInt("correct_count"),
        rs.getInt("current_streak"),
        rs.getInt("best_streak"),
        rs.getObject("final_rank") == null ? null : rs.getInt("final_rank"),
        iso(rs.getTimestamp("completed_at"))), gameId);

    boolean isParticipant = players.stream().anyMatch(p -> p.userId() == actor.userId());
    require(isParticipant || startedBy == actor.userId() || actor.isAdmin(),
        "FORBIDDEN", "Bạn không tham gia trận này.");

    Map<Long, List<GameChoiceDto>> choicesByQ = new HashMap<>();
    db.query("""
        SELECT gc.id, gc.game_question_id, gc.content_snapshot, gc.position, gc.is_correct
        FROM game_choices gc
        JOIN game_questions gq ON gq.id = gc.game_question_id
        WHERE gq.game_id = ?
        ORDER BY gc.game_question_id, gc.position
        """, rs -> {
      long gqid = rs.getLong("game_question_id");
      choicesByQ.computeIfAbsent(gqid, k -> new ArrayList<>())
          .add(new GameChoiceDto(
              rs.getLong("id"),
              rs.getString("content_snapshot"),
              rs.getInt("position"),
              revealAnswers && rs.getBoolean("is_correct")));
    }, gameId);

    List<GameQuestionDto> questions = db.query("""
        SELECT id, source_question_id, type, content_snapshot, image_url,
               time_limit_ms, points, explanation, position
        FROM game_questions
        WHERE game_id = ?
        ORDER BY position, id
        """, (rs, n) -> {
      long gqid = rs.getLong("id");
      return new GameQuestionDto(
          gqid,
          rs.getObject("source_question_id") == null ? null : rs.getLong("source_question_id"),
          rs.getString("type"),
          rs.getString("content_snapshot"),
          rs.getString("image_url"),
          rs.getInt("time_limit_ms"),
          rs.getInt("points"),
          revealAnswers ? rs.getString("explanation") : null,
          rs.getInt("position"),
          choicesByQ.getOrDefault(gqid, List.of()));
    }, gameId);

    Map<String, List<Long>> pickedByRound = new HashMap<>();
    db.query("""
        SELECT rc.round_id, rc.game_choice_id
        FROM round_choices rc
        JOIN player_rounds pr ON pr.id = rc.round_id
        WHERE pr.game_id = ?
        ORDER BY rc.round_id, rc.game_choice_id
        """, rs -> {
      String rid = rs.getString("round_id");
      pickedByRound.computeIfAbsent(rid, k -> new ArrayList<>()).add(rs.getLong("game_choice_id"));
    }, gameId);

    List<PlayerRoundDto> rounds = db.query("""
        SELECT id, game_player_id, game_question_id, status,
               started_at, deadline_at, answered_at, score, bonus
        FROM player_rounds
        WHERE game_id = ?
        ORDER BY game_player_id, started_at, id
        """, (rs, n) -> {
      String rid = rs.getString("id");
      return new PlayerRoundDto(
          rid,
          rs.getLong("game_player_id"),
          rs.getLong("game_question_id"),
          rs.getString("status"),
          iso(rs.getTimestamp("started_at")),
          iso(rs.getTimestamp("deadline_at")),
          iso(rs.getTimestamp("answered_at")),
          rs.getInt("score"),
          rs.getInt("bonus"),
          pickedByRound.getOrDefault(rid, List.of()));
    }, gameId);

    return new GameDetailDto(
        (String) g.get("id"),
        (String) g.get("room_id"),
        (String) g.get("room_code"),
        (String) g.get("room_title"),
        ((Number) g.get("quiz_set_id")).longValue(),
        (String) g.get("quiz_title_snapshot"),
        (String) g.get("mode"),
        ((Number) g.get("question_time_ms")).intValue(),
        Boolean.TRUE.equals(g.get("shuffle_questions")),
        Boolean.TRUE.equals(g.get("shuffle_choices")),
        Boolean.TRUE.equals(g.get("streak_bonus")),
        status,
        startedBy,
        iso(g.get("started_at")),
        iso(g.get("ended_at")),
        (String) g.get("cancel_reason"),
        questions,
        players,
        rounds);
  }

  /** Kết quả của riêng người gọi; khách vẫn xem được trận mình đã chơi. */
  public MyResultDto getMyResult(AuthService.Identity actor, String gameId) {
    GameDetailDto game = getDetail(actor, gameId);
    GamePlayerDto me = game.players().stream()
        .filter(p -> p.userId() == actor.userId())
        .findFirst()
        .orElseThrow(() -> new Problem("FORBIDDEN", "Bạn không tham gia trận này."));
    return new MyResultDto(
        game.id(),
        game.quizTitleSnapshot(),
        game.status(),
        game.startedAt(),
        game.endedAt(),
        game.players().size(),
        me,
        game.questions(),
        game.rounds().stream().filter(r -> r.gamePlayerId() == me.id()).toList());
  }

  public List<GlobalLeaderboardEntryDto> leaderboard() {
    return db.query("""
        SELECT u.id AS user_id, u.display_name,
               COUNT(DISTINCT gp.id) AS games_played,
               COALESCE(SUM(gp.final_rank = 1), 0) AS wins,
               COALESCE(SUM(gp.total_score), 0) AS total_score,
               COALESCE(SUM(gp.correct_count), 0) AS total_correct,
               COALESCE(SUM(rc.round_cnt), 0) AS total_rounds
        FROM game_players gp
        JOIN games g ON g.id = gp.game_id AND g.status = 'FINISHED'
        JOIN users u ON u.id = gp.user_id AND u.is_guest = FALSE
        LEFT JOIN (
            SELECT game_player_id, COUNT(*) AS round_cnt
            FROM player_rounds
            GROUP BY game_player_id
        ) rc ON rc.game_player_id = gp.id
        GROUP BY u.id, u.display_name
        ORDER BY total_score DESC, wins DESC, u.id ASC
        """, (rs, n) -> {
      int totalRounds = rs.getInt("total_rounds");
      int totalCorrect = rs.getInt("total_correct");
      return new GlobalLeaderboardEntryDto(
          rs.getLong("user_id"),
          rs.getString("display_name"),
          rs.getInt("games_played"),
          rs.getInt("wins"),
          rs.getInt("total_score"),
          totalRounds == 0 ? 0.0 : (double) totalCorrect / totalRounds);
    });
  }
}
