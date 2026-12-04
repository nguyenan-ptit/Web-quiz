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

  @BeforeEach void setup() {
    round("ACTIVE");
    db.on("select user_id from game_players", 1L);
    db.on("from game_choices", List.of(FakeDb.row("id", 11L, "is_correct", true), FakeDb.row("id", 12L, "is_correct", false)));
  }
  void round(String status) {
    db.on("from player_rounds", List.of(FakeDb.row("game_player_id", 5L, "game_question_id", 6L, "status", status, "deadline_ms", 1000L)));
  }
  @Test void luotKhongTonTai() { db.on("from player_rounds", List.of()); fails("ROUND_NOT_ACTIVE", () -> game.submitAnswer("r", 1, List.of(11L), 0)); }
  @Test void luotCuaNguoiKhac() { fails("FORBIDDEN", () -> game.submitAnswer("r", 2, List.of(11L), 0)); assertTrue(db.writes.isEmpty()); }
  @ParameterizedTest @ValueSource(strings = {"CORRECT", "WRONG", "TIMEOUT", "CANCELLED"})
  void luotDaChotT06(String status) { round(status); fails("ROUND_NOT_ACTIVE", () -> game.submitAnswer("r", 1, List.of(11L), 0)); assertTrue(db.writes.isEmpty()); }
  @ParameterizedTest @ValueSource(longs = {1000, 1001})
  void denDungHoacSauHanLaHetGioT07(long at) {
    game.submitAnswer("r", 1, List.of(11L), at);
    var w = db.writes("status = 'TIMEOUT'");
    assertEquals(1, w.size());
    assertTrue(w.get(0).sql().contains("AND status = 'ACTIVE'"));
  }
  @Test void hetGioNhungLuotVuaBiChotNoiKhac() {
    db.affects("TIMEOUT", 0);
    fails("ROUND_NOT_ACTIVE", () -> game.submitAnswer("r", 1, List.of(11L), 1000));
  }
  @Test void conHanThiKhongBiTinhHetGio() { game.submitAnswer("r", 1, List.of(11L), 999); assertFalse(db.wrote("TIMEOUT")); }

  @Disabled("Người 3 chưa làm: chưa chấm điểm đáp án")
  @Test void dapAnDungT03() { game.submitAnswer("r", 1, List.of(11L), 500); assertEquals(1, db.writes("player_rounds").size()); assertTrue(db.writes.toString().contains("CORRECT")); }
  @Disabled("Người 3 chưa làm: chưa chấm điểm đáp án")
  @Test void dapAnSaiT04() { game.submitAnswer("r", 1, List.of(12L), 500); assertTrue(db.writes.toString().contains("WRONG")); }
  @Disabled("Người 3 chưa làm: chưa kiểm tra lựa chọn thuộc câu hỏi")
  @Test void luaChonKhongThuocCau() { fails("INVALID_CHOICE", () -> game.submitAnswer("r", 1, List.of(99L), 500)); }
}
