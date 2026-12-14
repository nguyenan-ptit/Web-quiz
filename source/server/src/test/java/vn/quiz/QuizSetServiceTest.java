package vn.quiz;

import static org.junit.jupiter.api.Assertions.*;
import static vn.quiz.Fixtures.*;

import java.util.*;
import java.util.stream.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import vn.quiz.QuizSetService.*;

@DisplayName("Người 2 - Bộ đề và câu hỏi")
class QuizSetServiceTest {

  final FakeDb db = new FakeDb();
  final QuizSetService sets = new QuizSetService(db, FakeDb.tx(), CLOCK);

  static QuestionInput q(String type, int choices, int correct) {
    return q(type, choices, correct, null, 100);
  }

  static QuestionInput q(String type, int choices, int correct, Integer time, Integer points) {
    return new QuestionInput(
      type,
      " Câu ",
      null,
      time,
      points,
      " ",
      IntStream.range(0, choices)
        .mapToObj(i -> new ChoiceInput(" c" + i + " ", i < correct))
        .toList()
    );
  }

  @BeforeEach
  void setup() {
    db.on("SELECT owner_id FROM quiz_sets", List.of(FakeDb.row("owner_id", 1L)));
    db.on(
      "JOIN quiz_sets s ON s.id = q.quiz_set_id",
      List.of(FakeDb.row("quiz_set_id", 10L, "owner_id", 1L))
    );
    db.on(
      "SELECT id, owner_id, title",
      FakeDb.row("id", 10L, "owner_id", 1L, "title", "De", "visibility", "PRIVATE")
    );
    db.on("MAX(position)", 4);
    db.on("LAST_INSERT_ID", 77L);
    db.on("SELECT id FROM questions", List.of(1L, 2L, 3L));
    db.on(
      "FROM choices",
      List.of(
        FakeDb.row("id", 5L, "question_id", 7L, "content", "c", "position", 1, "is_correct", true)
      )
    );
    questions(
      List.of(
        FakeDb.row(
          "id",
          7L,
          "quiz_set_id",
          10L,
          "type",
          "SINGLE",
          "content",
          "Q",
          "points",
          100,
          "position",
          1
        )
      )
    );
    db.on(
      "FROM questions WHERE id = ?",
      FakeDb.row(
        "id",
        77L,
        "quiz_set_id",
        10L,
        "type",
        "SINGLE",
        "content",
        "Q",
        "points",
        100,
        "position",
        5
      )
    );
  }

  void questions(List<Map<String, Object>> rows) {
    db.on(
      "FROM questions WHERE quiz_set_id = ? AND deleted_at IS NULL ORDER BY position, id",
      rows
    );
    db.on("SELECT id FROM questions WHERE quiz_set_id", List.of(1L, 2L, 3L));
  }

  @Nested
  class KiemTraCauHoiBR09 {

    @ParameterizedTest
    @CsvSource({ "SINGLE,2,1", "SINGLE,6,1", "MULTIPLE,4,1", "MULTIPLE,4,4", "TRUE_FALSE,2,1" })
    void hopLe(String t, int n, int c) {
      assertDoesNotThrow(() -> QuizSetService.validateQuestion(q(t, n, c)));
    }

    @ParameterizedTest
    @CsvSource({
      "SINGLE,1,1",
      "SINGLE,7,1",
      "SINGLE,4,0",
      "SINGLE,4,2",
      "MULTIPLE,4,0",
      "TRUE_FALSE,3,1",
      "TRUE_FALSE,2,0",
      "TRUE_FALSE,2,2",
      "LA,4,1",
    })
    void khongHopLe(String t, int n, int c) {
      fails("BAD_REQUEST", () -> QuizSetService.validateQuestion(q(t, n, c)));
    }

    @ParameterizedTest
    @ValueSource(ints = { 4999, 300001, 0 })
    void thoiGianSai(int t) {
      fails("BAD_REQUEST", () -> QuizSetService.validateQuestion(q("SINGLE", 4, 1, t, 100)));
    }

    @ParameterizedTest
    @ValueSource(ints = { 5000, 300000 })
    void thoiGianBien(int t) {
      assertEquals(t, QuizSetService.validateQuestion(q("SINGLE", 4, 1, t, 100)).timeLimitMs());
    }

    @ParameterizedTest
    @ValueSource(ints = { 9, 1001 })
    void diemSai(int p) {
      fails("BAD_REQUEST", () -> QuizSetService.validateQuestion(q("SINGLE", 4, 1, null, p)));
    }

    @ParameterizedTest
    @ValueSource(ints = { 10, 1000 })
    void diemBien(int p) {
      assertEquals(p, QuizSetService.validateQuestion(q("SINGLE", 4, 1, null, p)).points());
    }

    @Test
    void cacOTrong() {
      var ok = q("SINGLE", 2, 1).choices();
      fails("BAD_REQUEST", () -> QuizSetService.validateQuestion(null));
      fails("BAD_REQUEST", () ->
        QuizSetService.validateQuestion(new QuestionInput("SINGLE", " ", null, null, 100, null, ok))
      );
      fails("BAD_REQUEST", () ->
        QuizSetService.validateQuestion(
          new QuestionInput("SINGLE", "x", null, null, 100, null, null)
        )
      );
      fails("BAD_REQUEST", () ->
        QuizSetService.validateQuestion(
          new QuestionInput(
            "SINGLE",
            "x",
            null,
            null,
            100,
            null,
            List.of(new ChoiceInput("a", true), new ChoiceInput(" ", false))
          )
        )
      );
    }

    @Test
    void catKhoangTrangVaGiaTriMacDinh() {
      var r = QuizSetService.validateQuestion(q(null, 4, 1, null, null));
      assertEquals("SINGLE", r.type());
      assertEquals("Câu", r.content());
      assertEquals(100, r.points());
      assertNull(r.explanation());
      assertEquals("c0", r.choices().get(0).content());
    }
  }

  @Nested
  class QuyenSoHuuBR08 {

    @Test
    void nguoiKhacBiChan() {
      fails("FORBIDDEN", () -> sets.getOwned(user(2), 10));
      fails("FORBIDDEN", () -> sets.update(user(2), 10, new SetInput("a", "", "PUBLIC")));
      fails("FORBIDDEN", () -> sets.softDelete(user(2), 10));
      fails("FORBIDDEN", () -> sets.addQuestion(user(2), 10, q("SINGLE", 4, 1)));
      fails("FORBIDDEN", () -> sets.updateQuestion(user(2), 7, q("SINGLE", 4, 1)));
      fails("FORBIDDEN", () -> sets.softDeleteQuestion(user(2), 7));
      fails("FORBIDDEN", () -> sets.moveQuestion(user(2), 7, 1));
      fails("FORBIDDEN", () -> sets.importCsv(user(2), 10, "x"));
      fails("FORBIDDEN", () -> sets.stats(user(2), 10));
      assertTrue(db.writes.isEmpty());
    }

    @Test
    void khachBiChan() {
      fails("FORBIDDEN", () -> sets.create(guest(1), new SetInput("a", "", "PUBLIC")));
      fails("FORBIDDEN", () -> sets.getOwned(guest(1), 10));
      fails("FORBIDDEN", () -> sets.copyPublic(guest(1), 10));
      fails("FORBIDDEN", () -> sets.list(guest(1), "mine"));
    }

    @Test
    void boDeKhongTonTai() {
      db.on("SELECT owner_id FROM quiz_sets", List.of());
      fails("NOT_FOUND", () -> sets.getOwned(user(1), 10));
    }
  }

  @Nested
  class BoDe {

    @Test
    void tao() {
      sets.create(user(1), new SetInput(" Đề ", " ", null));
      assertEquals(
        Arrays.asList(1L, "Đề", null, "PRIVATE"),
        db.writes("INSERT INTO quiz_sets").get(0).args()
      );
    }

    @Test
    void taoSai() {
      fails("BAD_REQUEST", () -> sets.create(user(1), null));
      fails("BAD_REQUEST", () -> sets.create(user(1), new SetInput(" ", "", "PUBLIC")));
      fails("BAD_REQUEST", () -> sets.create(user(1), new SetInput("a".repeat(201), "", "PUBLIC")));
      fails("BAD_REQUEST", () -> sets.create(user(1), new SetInput("a", "", "X")));
    }

    @Test
    void sua() {
      sets.update(user(1), 10, new SetInput("Moi", "d", "PUBLIC"));
      assertEquals("Moi", db.writes("UPDATE quiz_sets SET title").get(0).args().get(0));
    }

    @Test
    void xoaMem() {
      sets.softDelete(user(1), 10);
      assertTrue(db.wrote("SET deleted_at"));
      assertFalse(db.wrote("DELETE"));
    }

    @Test
    void saoChepTaoBanRieng() {
      db.on(
        "visibility = 'PUBLIC'",
        List.of(FakeDb.row("id", 10L, "title", "De", "description", null))
      );
      db.on(
        "AS question_count",
        List.of(
          FakeDb.row(
            "id",
            77L,
            "owner_id",
            2L,
            "owner_name",
            "B",
            "title",
            "De (bản sao)",
            "description",
            null,
            "visibility",
            "PRIVATE",
            "copied_from_id",
            10L,
            "question_count",
            1,
            "play_count",
            0,
            "updated_at",
            null
          )
        )
      );
      assertEquals(10L, sets.copyPublic(user(2), 10).copiedFromId());
      var w = db.writes("INSERT INTO quiz_sets").get(0);
      assertEquals("De (bản sao)", w.args().get(1));
      assertTrue(w.sql().contains("'PRIVATE'"));
      assertEquals(1, db.writes("INSERT INTO questions").size());
      assertEquals(List.of(77L, "c", 1, true), db.writes("INSERT INTO choices").get(0).args());
    }

    @Test
    void khongSaoChepDeRiengTu() {
      db.on("visibility = 'PUBLIC'", List.of());
      fails("NOT_FOUND", () -> sets.copyPublic(user(2), 10));
    }

    @Test
    void phamViLa() {
      fails("BAD_REQUEST", () -> sets.list(user(1), "tatca"));
    }

    @Test
    void thongKe() {
      db.on(
        "AS question_count",
        List.of(
          FakeDb.row(
            "id",
            10L,
            "owner_id",
            1L,
            "owner_name",
            "A",
            "title",
            "De",
            "description",
            "d",
            "visibility",
            "PRIVATE",
            "copied_from_id",
            null,
            "question_count",
            1,
            "play_count",
            1,
            "updated_at",
            null
          )
        )
      );
      db.on("AS game_count", FakeDb.row("game_count", 1L, "player_count", 2L, "avg_score", 139.5));
      db.on(
        "AS attempts",
        List.of(
          FakeDb.row(
            "question_id",
            1L,
            "position",
            1,
            "content",
            "a",
            "type",
            "SINGLE",
            "attempts",
            4,
            "correct_cnt",
            3,
            "timeout_cnt",
            1,
            "avg_time_ms",
            5.0
          ),
          FakeDb.row(
            "question_id",
            2L,
            "position",
            2,
            "content",
            "b",
            "type",
            "SINGLE",
            "attempts",
            0,
            "correct_cnt",
            0,
            "timeout_cnt",
            0,
            "avg_time_ms",
            0.0
          )
        )
      );
      var s = sets.stats(user(1), 10);
      assertEquals(139.5, s.avgScore());
      assertEquals(0.75, s.questions().get(0).correctRate());
      assertEquals(0.0, s.questions().get(1).correctRate());
    }
  }

  @Nested
  class CauHoi {

    @Test
    void themVaoCuoi() {
      sets.addQuestion(user(1), 10, q("SINGLE", 4, 1));
      assertEquals(5, db.writes("INSERT INTO questions").get(0).args().get(7));
      assertEquals(4, db.writes("INSERT INTO choices").size());
    }

    @Test
    void suaThayToanBoLuaChon() {
      sets.updateQuestion(user(1), 7, q("SINGLE", 3, 1));
      assertTrue(db.wrote("DELETE FROM choices"));
      assertEquals(3, db.writes("INSERT INTO choices").size());
    }

    @Test
    void cauSaiThiKhongGhi() {
      fails("BAD_REQUEST", () -> sets.updateQuestion(user(1), 7, q("SINGLE", 4, 0)));
      assertTrue(db.writes.isEmpty());
    }

    @Test
    void xoaMemVaDanhSoLai() {
      db.on("SELECT id FROM questions", List.of(1L, 3L));
      sets.softDeleteQuestion(user(1), 2);
      assertTrue(db.wrote("UPDATE questions SET deleted_at"));
      assertEquals(
        List.of(List.of(1, 1L), List.of(2, 3L)),
        db.writes("SET position").stream().map(FakeDb.Write::args).toList()
      );
    }

    @Test
    void doiThuTu() {
      sets.moveQuestion(user(1), 2, -1);
      assertEquals(
        List.of(2L, 1L, 3L),
        db
          .writes("SET position")
          .stream()
          .map(w -> w.args().get(1))
          .toList()
      );
    }

    @Test
    void doiThuTuOMepKhongGhi() {
      sets.moveQuestion(user(1), 1, -1);
      sets.moveQuestion(user(1), 3, 1);
      assertTrue(db.writes.isEmpty());
    }

    @Test
    void huongSai() {
      fails("BAD_REQUEST", () -> sets.moveQuestion(user(1), 2, 0));
    }
  }

  @Nested
  @DisplayName("Bàn giao cho Người 3")
  class BanGiao {

    void owner(String visibility) {
      db.on(
        "SELECT owner_id, visibility",
        List.of(FakeDb.row("owner_id", 1L, "visibility", visibility))
      );
    }

    @Test
    void chuSoHuuNhanDuDapAn() {
      owner("PRIVATE");
      assertTrue(sets.loadPlayableQuizSet(1, 10).questions().get(0).choices().get(0).isCorrect());
    }

    @Test
    void deCongKhaiAiCungChoiDuoc() {
      owner("PUBLIC");
      assertEquals(1, sets.loadPlayableQuizSet(2, 10).questions().size());
    }

    @Test
    void deRiengTuCuaNguoiKhac() {
      owner("PRIVATE");
      fails("FORBIDDEN", () -> sets.loadPlayableQuizSet(2, 10));
    }

    @Test
    void deRong() {
      owner("PRIVATE");
      db.on("SELECT id, quiz_set_id", List.of());
      fails("BAD_REQUEST", () -> sets.loadPlayableQuizSet(1, 10));
    }

    @Test
    void deDaXoa() {
      db.on("SELECT owner_id, visibility", List.of());
      fails("NOT_FOUND", () -> sets.loadPlayableQuizSet(1, 10));
    }
  }

  @Nested
  class NhapCsv {

    static final String H = "type,content,c1,c2,c3,c4,correct,timeSec,points,explanation\n";

    ImportResultDto run(String rows) {
      return sets.importCsv(user(1), 10, H + rows);
    }

    List<Object> question() {
      return db.writes("INSERT INTO questions").get(0).args();
    }

    List<Object> correct() {
      return db
        .writes("INSERT INTO choices")
        .stream()
        .filter(w -> (Boolean) w.args().get(3))
        .map(w -> w.args().get(1))
        .toList();
    }

    void error(String row, String text) {
      var r = run(row);
      assertEquals(0, r.added());
      assertTrue(
        r.errors().get(0).startsWith("Dòng 2:") && r.errors().get(0).contains(text),
        r.errors().toString()
      );
      assertTrue(db.writes.isEmpty());
    }

    @Test
    void baLoaiCau() {
      var r = run(
        "SINGLE,a,w,x,y,z,2,20,100,ok\nMULTIPLE,b,w,x,y,z,1|3,30,100,\nTRUE_FALSE,p,Đúng,Sai,1,15,100,"
      );
      assertEquals(3, r.added());
      assertEquals(List.of(), r.errors());
      assertEquals(List.of("x", "w", "y", "Đúng"), correct());
      assertEquals(20000, question().get(4));
      assertEquals(
        List.of(5, 6, 7),
        db
          .writes("INSERT INTO questions")
          .stream()
          .map(w -> w.args().get(7))
          .toList()
      );
    }

    @Test
    void dauPhayTrongNgoacKep() {
      run("SINGLE,\"Chọn, một\",a,b,c,d,2,20,100,");
      assertEquals("Chọn, một", question().get(2));
      assertEquals(List.of("b"), correct());
    }

    @Test
    void ngoacKepVaXuongDong() {
      run("SINGLE,\"Nói \"\"x\"\",\nhai\",a,b,c,d,2,20,100,");
      assertEquals("Nói \"x\",\nhai", question().get(2));
    }

    @Test
    void luaChonLaSo() {
      run("SINGLE,HTTPS,80,443,21,22,2,20,100,");
      assertEquals(List.of("443"), correct());
    }

    @Test
    void dongDuocBangTinhDemOTrong() {
      assertEquals(1, run("TRUE_FALSE,p,Đúng,Sai,1,15,100,,,").added());
      assertEquals(1, run("SINGLE,q,a,b,,,2,20,100,").added());
      assertEquals(List.of("Đúng", "b"), correct());
    }

    @Test
    void windowsVaBom() {
      assertEquals(
        1,
        sets.importCsv(user(1), 10, "﻿" + H.trim() + "\r\nSINGLE,a,w,x,y,z,1,,,\r\n\r\n").added()
      );
      assertNull(question().get(4));
      assertEquals(100, question().get(5));
    }

    @Test
    void khongCoTieuDe() {
      assertEquals(1, sets.importCsv(user(1), 10, "SINGLE,a,w,x,y,z,1,,,").added());
    }

    @Test
    void quenNgoacKep() {
      error("SINGLE,Chọn, một,a,b,c,d,2,20,100,", "ngoặc kép");
    }

    @Test
    void dapAnNgoaiPham() {
      error("SINGLE,q,a,b,c,d,9,20,100,", "từ 1 đến 4");
    }

    @Test
    void thieuDapAn() {
      error("SINGLE,q,a,b,c,d,,20,100,", "từ 1 đến 4");
    }

    @Test
    void soQuaLon() {
      error("SINGLE,q,a,b,c,d,99999999999,20,100,", "số nguyên");
    }

    @Test
    void thoiGianKhongPhaiSo() {
      error("SINGLE,q,a,b,c,d,1,abc,100,", "Cột thời gian");
    }

    @Test
    void thieuCot() {
      error("SINGLE,q,a,b,1", "Thiếu cột");
    }

    @Test
    void haiDapAnChoCauMotDapAn() {
      error("SINGLE,q,a,b,c,d,1|2,20,100,", "đúng 1 đáp án");
    }

    @Test
    void dongLoiKhongChanDongDung() {
      var r = run("SINGLE,q,a,b\nSINGLE,ok,a,b,c,d,1,,,");
      assertEquals(1, r.added());
      assertEquals(1, r.errors().size());
    }

    @Test
    void retryImportsOnlyCorrectedRows() {
      String failed = "SINGLE,\"B, \"\"hai\"\"\ndòng\",a,b,c,d,9,,,";
      var partial = run("SINGLE,A,a,b,c,d,1,,,\n" + failed);
      assertEquals(1, partial.added());
      assertEquals(H + failed, partial.retryCsv());
      var corrected = sets.importCsv(user(1), 10, partial.retryCsv().replace(",9,,,", ",2,,,"));
      assertEquals(1, corrected.added());
      assertTrue(corrected.errors().isEmpty());
      assertEquals("", corrected.retryCsv());
      assertEquals(
        List.of("A", "B, \"hai\"\ndòng"),
        db
          .writes("INSERT INTO questions")
          .stream()
          .map(w -> w.args().get(2))
          .toList()
      );
    }

    @Test
    void thieuNgoacDong() {
      fails("BAD_REQUEST", () -> run("SINGLE,\"q,a,b,c,d,1,20,100,"));
    }

    @Test
    void rong() {
      fails("BAD_REQUEST", () -> sets.importCsv(user(1), 10, " "));
    }
  }

  @Nested
  class ChiaSeLienKet {

    static final String TOKEN = "K7QX2M9P";

    void summary(long owner) {
      db.on(
        "AS question_count",
        List.of(
          FakeDb.row(
            "id",
            10L,
            "owner_id",
            owner,
            "owner_name",
            "A",
            "title",
            "De",
            "description",
            null,
            "visibility",
            "PRIVATE",
            "copied_from_id",
            null,
            "question_count",
            1,
            "play_count",
            0,
            "updated_at",
            null
          )
        )
      );
    }

    @Test
    void batTaoLienKetMoi() {
      db.on("SELECT share_code", (Object) null);
      String t = sets.enableShare(user(1), 10).shareCode();
      assertTrue(t.matches("[A-HJ-NP-Z2-9]{8}"), t);
      assertEquals(List.of(t, 10L), db.writes("SET share_code = ?").get(0).args());
    }

    @Test
    void batLaiGiuLienKetCu() {
      db.on("SELECT share_code", TOKEN);
      assertEquals(TOKEN, sets.enableShare(user(1), 10).shareCode());
      assertFalse(db.wrote("SET share_code"));
    }

    @Test
    void tatLienKet() {
      sets.disableShare(user(1), 10);
      assertTrue(db.wrote("SET share_code = NULL"));
    }

    @Test
    void chiChuSoHuuBatTat() {
      fails("FORBIDDEN", () -> sets.enableShare(user(2), 10));
      fails("FORBIDDEN", () -> sets.disableShare(user(2), 10));
      fails("FORBIDDEN", () -> sets.enableShare(guest(1), 10));
      assertTrue(db.writes.isEmpty());
    }

    @Test
    void xemQuaLienKetKhongLoDapAn() {
      db.on("WHERE share_code = ?", List.of(10L));
      summary(1);
      var shared = sets.getShared(user(2), TOKEN);
      assertFalse(shared.mine());
      assertEquals(List.of(new SharedQuestionDto(1, "SINGLE", "Q", 1)), shared.questions());
      assertTrue(sets.getShared(user(1), TOKEN).mine());
    }

    @Test
    void lienKetSaiHoacDaTat() {
      db.on("WHERE share_code = ?", List.of());
      fails("NOT_FOUND", () -> sets.getShared(user(2), TOKEN));
      fails("NOT_FOUND", () -> sets.getShared(user(2), "ngan"));
      fails("NOT_FOUND", () -> sets.getShared(user(2), null));
      fails("NOT_FOUND", () -> sets.copyShared(user(2), "' OR 1=1"));
      fails("NOT_FOUND", () -> sets.getShared(user(2), "K7QX2M90"));
    }

    @Test
    void maKhongPhanBietHoaThuong() {
      db.answer("WHERE share_code = ?", args -> {
        assertEquals("K7QX2M9P", args[0]);
        return List.of(10L);
      });
      summary(1);
      assertDoesNotThrow(() -> sets.getShared(user(2), " k7qx2m9p "));
    }

    @Test
    void saoChepQuaLienKetKeCaRiengTu() {
      db.on("share_code = ?", List.of(FakeDb.row("id", 10L, "title", "De", "description", null)));
      summary(2);
      sets.copyShared(user(2), TOKEN);
      assertEquals(
        Arrays.asList(2L, "De (bản sao)", null, 10L),
        db.writes("INSERT INTO quiz_sets").get(0).args()
      );
      fails("FORBIDDEN", () -> sets.copyShared(guest(3), TOKEN));
    }
  }
}
