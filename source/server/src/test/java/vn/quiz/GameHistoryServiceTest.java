package vn.quiz;

import static org.junit.jupiter.api.Assertions.*;
import static vn.quiz.Fixtures.*;

import java.sql.Timestamp;
import java.util.*;
import org.junit.jupiter.api.*;

@DisplayName("Người 2 - Lịch sử và xếp hạng")
class GameHistoryServiceTest {

  final FakeDb db = new FakeDb();
  final GameHistoryService history = new GameHistoryService(db);

  @BeforeEach
  void setup() {
    game("FINISHED");
    db.on(
      "FROM game_players WHERE game_id",
      List.of(player(101, 1, 149, 1), player(102, 2, 130, 2))
    );
    db.on(
      "FROM game_choices",
      List.of(
        FakeDb.row(
          "id",
          31L,
          "game_question_id",
          21L,
          "content_snapshot",
          "TCP",
          "position",
          1,
          "is_correct",
          true
        )
      )
    );
    db.on(
      "FROM game_questions WHERE game_id",
      List.of(
        FakeDb.row(
          "id",
          21L,
          "source_question_id",
          null,
          "type",
          "SINGLE",
          "content_snapshot",
          "Q",
          "image_url",
          null,
          "time_limit_ms",
          30000,
          "points",
          100,
          "explanation",
          "Vì…",
          "position",
          1
        )
      )
    );
    db.on("FROM round_choices", List.of(FakeDb.row("round_id", "r1", "game_choice_id", 31L)));
    db.on(
      "FROM player_rounds WHERE game_id",
      List.of(round("r1", 101, "CORRECT", 83), round("r2", 102, "TIMEOUT", 0))
    );
  }

  void game(String status) {
    db.on(
      "FROM games g JOIN rooms rm ON rm.id = g.room_id WHERE g.id",
      List.of(
        FakeDb.row(
          "id",
          "g",
          "quiz_set_id",
          1L,
          "question_time_ms",
          30000,
          "quiz_title_snapshot",
          "Đề lúc chơi",
          "status",
          status,
          "started_by",
          1L,
          "started_at",
          Timestamp.from(NOW)
        )
      )
    );
  }

  static Map<String, Object> player(long id, long user, int score, int rank) {
    return FakeDb.row(
      "id",
      id,
      "user_id",
      user,
      "display_name_snapshot",
      "U" + user,
      "status",
      "COMPLETED",
      "shuffle_seed",
      1L,
      "total_score",
      score,
      "correct_count",
      1,
      "current_streak",
      0,
      "best_streak",
      1,
      "final_rank",
      rank,
      "completed_at",
      null
    );
  }

  static Map<String, Object> round(String id, long gp, String status, int score) {
    return FakeDb.row(
      "id",
      id,
      "game_player_id",
      gp,
      "game_question_id",
      21L,
      "status",
      status,
      "started_at",
      Timestamp.from(NOW),
      "deadline_at",
      Timestamp.from(NOW),
      "answered_at",
      null,
      "score",
      score,
      "bonus",
      0
    );
  }

  @Test
  void chiTietTran() {
    var d = history.getDetail(user(2), "g");
    assertEquals("Đề lúc chơi", d.quizTitleSnapshot());
    assertEquals("2026-12-03T00:00:00Z", d.startedAt());
    assertTrue(d.questions().get(0).choices().get(0).isCorrect());
    assertEquals(List.of(31L), d.rounds().get(0).choiceIds());
    assertEquals(List.of(), d.rounds().get(1).choiceIds());
    assertEquals("TIMEOUT", d.rounds().get(1).status());
  }

  @Test
  void dangChoiThiGiauDapAn() {
    game("RUNNING");
    var q = history.getDetail(user(2), "g").questions().get(0);
    assertFalse(q.choices().get(0).isCorrect());
    assertNull(q.explanation());
  }

  @Test
  void nguoiNgoaiBiChan() {
    fails("FORBIDDEN", () -> history.getDetail(user(9), "g"));
  }

  @Test
  void adminXemDuoc() {
    assertEquals(2, history.getDetail(admin(9), "g").players().size());
  }

  @Test
  void khachDaChoiXemDuoc() {
    assertEquals("g", history.getDetail(guest(2), "g").id());
  }

  @Test
  void khongTimThay() {
    db.on("FROM games g", List.of());
    fails("NOT_FOUND", () -> history.getDetail(user(1), "x"));
  }

  @Test
  void ketQuaCuaToiChiCoBaiCuaToi() {
    var r = history.getMyResult(user(2), "g");
    assertEquals(130, r.player().totalScore());
    assertEquals(2, r.playerCount());
    assertEquals(
      List.of("r2"),
      r.rounds().stream().map(GameHistoryService.PlayerRoundDto::id).toList()
    );
  }

  @Test
  void adminKhongChoiThiKhongCoKetQua() {
    fails("FORBIDDEN", () -> history.getMyResult(admin(9), "g"));
  }

  @Test
  void danhSachTheoVaiTro() {
    db.answer("AS my_rank", args -> {
      assertArrayEquals(new Object[] { 1L, 1L }, args);
      return List.of(
        FakeDb.row(
          "id",
          "g",
          "room_code",
          "ABC234",
          "room_title",
          "P",
          "quiz_title_snapshot",
          "D",
          "mode",
          "SELF_PACED",
          "status",
          "CANCELLED",
          "started_at",
          Timestamp.from(NOW),
          "ended_at",
          null,
          "player_count",
          2,
          "question_count",
          3,
          "host_name",
          "H",
          "my_rank",
          null,
          "my_score",
          null
        )
      );
    });
    for (String role : List.of("player", "HOST")) {
      var g = history.list(user(1), role).get(0);
      assertNull(g.myRank());
      assertNull(g.endedAt());
    }
  }

  @Test
  void vaiTroSaiVaKhach() {
    fails("BAD_REQUEST", () -> history.list(user(1), "x"));
    fails("FORBIDDEN", () -> history.list(guest(1), "player"));
  }
}
