package vn.quiz;

import static org.junit.jupiter.api.Assertions.*;
import static vn.quiz.Fixtures.*;

import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

@DisplayName("Người 3 - Nhận đáp án")
class GameServiceTest {

  final FakeDb db = new FakeDb();
  final GameService game = new GameService(db, org.mockito.Mockito.mock(RoomService.class));

  @BeforeEach
  void setup() {
    round("ACTIVE");
    db.on("select user_id from game_players", 1L);
    db.on(
      "from game_choices",
      List.of(FakeDb.row("id", 11L, "is_correct", 1), FakeDb.row("id", 12L, "is_correct", 0))
    );
    db.on("select current_streak", 0)
      .on("select game_id from game_players", "g")
      .on("select total_score", 10)
      .on("select shuffle_seed", 1L)
      .on("select shuffle_questions", false)
      .on("select * from game_questions", List.of(FakeDb.row("id", 6L)))
      .on("select points", 100)
      .on("select time_limit_ms", 1000)
      .on("select streak_bonus", false);
  }

  @Test
  void timeoutAdvancesThenFinishesWithoutAConnection() {
    var first = FakeDb.row("id", 6L);
    var last = FakeDb.row(
      "id",
      7L,
      "time_limit_ms",
      1000,
      "type",
      "SINGLE",
      "content_snapshot",
      "Q2",
      "image_url",
      null,
      "points",
      100
    );
    db.on("select * from game_questions", List.of(first, last));
    db.on(
      "from player_rounds where id",
      FakeDb.row("game_id", "g", "game_player_id", 5L, "game_question_id", 6L)
    );
    var advanced = game.timeoutRound("r1");
    assertEquals(1, advanced.nextQuestion().index());
    assertFalse(advanced.playerFinished());
    db.on(
      "from player_rounds where id",
      FakeDb.row("game_id", "g", "game_player_id", 5L, "game_question_id", 7L)
    );
    var finished = game.timeoutRound(advanced.nextQuestion().roundId());
    assertTrue(finished.playerFinished());
    assertTrue(finished.gameFinished());
    assertEquals(10, finished.totalScore());
    assertTrue(db.wrote("set gp.final_rank"));
    assertTrue(db.wrote("set r.status = 'WAITING'"));
  }

  @Test
  void lastPlayerCanLeaveAndStillBeRanked() {
    db.on("select r.host_user_id", List.of(1L));
    assertTrue(game.leaveGame("R", "g", 2, null, false));
    assertTrue(db.wrote("pr.cancel_reason='PLAYER_LEFT'"));
    assertTrue(db.wrote("set status='LEFT', left_at="));
    assertTrue(db.wrote("set gp.final_rank"));
  }

  @Test
  void hostCanEndWithOnlineMembersAndRankAllPlayersAtTheirCurrentScore() {
    db.on("select r.host_user_id", List.of(1L));
    fails("FORBIDDEN", () -> game.leaveGame("R", "g", 2, null, true));
    fails("BAD_REQUEST", () -> game.leaveGame("R", "g", 1, 2L, true));
    assertTrue(db.writes.isEmpty());
    assertTrue(game.leaveGame("R", "g", 1, null, true));
    org.mockito.Mockito.verifyNoInteractions(game.rooms);
    assertTrue(db.wrote("status in ('PLAYING','DISCONNECTED')"));
    assertTrue(db.wrote("rank() over (order by total_score desc)"));
    assertFalse(db.wrote("set total_score"));
    assertTrue(db.wrote("cancel_reason='HOST_ENDED'"));
    assertFalse(db.wrote("update room_members"));
  }

  @Test
  void hostCannotLeaveEvenWithSuccessor() {
    db.on("select r.host_user_id", List.of(1L));
    fails("FORBIDDEN", () -> game.leaveGame("R", "g", 1, null, false));
    fails("FORBIDDEN", () -> game.leaveGame("R", "g", 1, 2L, false));
    assertTrue(db.writes.isEmpty());
  }

  void round(String status) {
    db.on(
      "from player_rounds",
      List.of(
        FakeDb.row(
          "game_player_id",
          5L,
          "game_question_id",
          6L,
          "status",
          status,
          "deadline_ms",
          1000L
        )
      )
    );
  }

  @Test
  void luotKhongTonTai() {
    db.on("from player_rounds", List.of());
    fails("ROUND_NOT_ACTIVE", () -> game.submitAnswer("r", 1, List.of(11L), 0));
  }

  @Test
  void luotCuaNguoiKhac() {
    fails("FORBIDDEN", () -> game.submitAnswer("r", 2, List.of(11L), 0));
    assertTrue(db.writes.isEmpty());
  }

  @ParameterizedTest
  @ValueSource(strings = { "CORRECT", "WRONG", "TIMEOUT", "CANCELLED" })
  void luotDaChotT06(String status) {
    round(status);
    fails("ROUND_NOT_ACTIVE", () -> game.submitAnswer("r", 1, List.of(11L), 0));
    assertTrue(db.writes.isEmpty());
  }

  @ParameterizedTest
  @ValueSource(longs = { 1000, 1001 })
  void denDungHoacSauHanLaHetGioT07(long at) {
    game.submitAnswer("r", 1, List.of(11L), at);
    var w = db.writes("status = 'TIMEOUT'");
    assertEquals(1, w.size());
    assertTrue(w.get(0).sql().contains("AND status = 'ACTIVE'"));
  }

  @Test
  void hetGioNhungLuotVuaBiChotNoiKhac() {
    db.affects("TIMEOUT", 0);
    fails("ROUND_NOT_ACTIVE", () -> game.submitAnswer("r", 1, List.of(11L), 1000));
  }

  @Test
  void conHanThiKhongBiTinhHetGio() {
    game.submitAnswer("r", 1, List.of(11L), 999);
    assertFalse(db.wrote("TIMEOUT"));
  }

  @Disabled("Người 3 chưa làm: chưa chấm điểm đáp án")
  @Test
  void dapAnDungT03() {
    game.submitAnswer("r", 1, List.of(11L), 500);
    assertEquals(1, db.writes("player_rounds").size());
    assertTrue(db.writes.toString().contains("CORRECT"));
  }

  @Disabled("Người 3 chưa làm: chưa chấm điểm đáp án")
  @Test
  void dapAnSaiT04() {
    game.submitAnswer("r", 1, List.of(12L), 500);
    assertTrue(db.writes.toString().contains("WRONG"));
  }

  @Disabled("Người 3 chưa làm: chưa kiểm tra lựa chọn thuộc câu hỏi")
  @Test
  void luaChonKhongThuocCau() {
    fails("INVALID_CHOICE", () -> game.submitAnswer("r", 1, List.of(99L), 500));
  }
}
