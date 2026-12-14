package vn.quiz;

import static org.junit.jupiter.api.Assertions.*;
import static vn.quiz.Fixtures.*;

import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

@DisplayName("Người 1 - Phòng và thành viên")
class RoomServiceTest {

  final FakeDb db = new FakeDb();
  final AuthService auth = new AuthService(db, FakeDb.tx(), CLOCK);
  final RoomService rooms = new RoomService(db, FakeDb.tx(), CLOCK, auth);

  @BeforeEach
  void setup() {
    room("WAITING", null, 20);
    db.on("SELECT status FROM users", "ACTIVE");
    db.on("SELECT room_id FROM room_members", List.of());
    db.on("SELECT user_id FROM room_members", List.of(1L, 2L));
    db.on("SELECT status FROM room_members", List.of());
    db.on("normalized_name=?", 0L);
    db.on("SELECT is_guest FROM users", false);
    db.on("u.is_guest=FALSE", List.of(2L, 3L));
  }

  void room(String status, String hash, int max) {
    db.on(
      "FROM rooms WHERE id=? FOR UPDATE",
      List.of(
        FakeDb.row("status", status, "host_user_id", 1L, "max_players", max, "password_hash", hash)
      )
    );
  }

  @Nested
  class TaoPhong {

    static final String OK = "{'title':' Phong ','displayName':'An','visibility':'PUBLIC'}";

    @Test
    void thanhCong() {
      String id = rooms.create(user(1), json(OK));
      var args = db.writes("INSERT INTO rooms").get(0).args();
      assertEquals(id, args.get(0));
      assertTrue(((String) args.get(1)).matches("[A-HJ-NP-Z2-9]{6}"));
      assertEquals("Phong", args.get(2));
      assertEquals(20, args.get(6));
      assertTrue(db.wrote("INSERT INTO room_members"));
    }

    @Test
    void matKhauDuocBam() {
      rooms.create(
        user(1),
        json("{'title':'P','displayName':'An','visibility':'PRIVATE','password':'bimat'}")
      );
      String hash = (String) db.writes("INSERT INTO rooms").get(0).args().get(5);
      assertNotEquals("bimat", hash);
      assertTrue(auth.bcrypt.matches("bimat", hash));
    }

    @Test
    void khachKhongDuocTao() {
      fails("FORBIDDEN", () -> rooms.create(guest(1), json(OK)));
    }

    @Test
    void dangOPhongKhac() {
      db.on("SELECT room_id FROM room_members", List.of("khac"));
      fails("ALREADY_IN_ROOM", () -> rooms.create(user(1), json(OK)));
      assertFalse(db.wrote("INSERT"));
    }

    @ParameterizedTest
    @ValueSource(
      strings = {
        "{'title':' ','displayName':'A','visibility':'PUBLIC'}",
        "{'displayName':'A','visibility':'PUBLIC'}",
        "{'title':'P','displayName':' ','visibility':'PUBLIC'}",
        "{'title':'P','displayName':'A','visibility':'X'}",
        "{'title':'P','displayName':'A','visibility':'PUBLIC','maxPlayers':1}",
        "{'title':'P','displayName':'A','visibility':'PUBLIC','maxPlayers':101}",
        "{'title':'P','displayName':'A','visibility':'PUBLIC','maxPlayers':2.5}",
      }
    )
    void duLieuSai(String s) {
      fails("BAD_REQUEST", () -> rooms.create(user(1), json(s)));
    }
  }

  @Nested
  class VaoPhong {

    void join(String password) {
      rooms.join(
        user(5),
        "R",
        json(
          "{'displayName':'An','password':" +
            (password == null ? "null" : "'" + password + "'") +
            "}"
        )
      );
    }

    @Test
    void thanhCong() {
      join(null);
      assertTrue(db.wrote("INSERT INTO room_members"));
    }

    @Test
    void vaoLaiSauKhiRoi() {
      db.on("SELECT status FROM room_members", List.of("LEFT"));
      join(null);
      assertTrue(db.wrote("UPDATE room_members SET display_name"));
      assertFalse(db.wrote("INSERT"));
    }

    @Test
    void daOTrongPhongThiKhongGhiLai() {
      db.on("SELECT room_id FROM room_members", List.of("R"));
      join(null);
      assertTrue(db.writes.isEmpty());
    }

    @Test
    void phongKhongChoBR02() {
      room("PLAYING", null, 20);
      fails("ROOM_NOT_WAITING", () -> join(null));
    }

    @Test
    void phongKhongTonTai() {
      db.on("FROM rooms WHERE id=? FOR UPDATE", List.of());
      fails("ROOM_NOT_FOUND", () -> join(null));
    }

    @Test
    void trungTenBR03() {
      db.on("normalized_name=?", 1L);
      fails("NAME_TAKEN", () -> join(null));
    }

    @Test
    void moiNguoiMotPhongBR04() {
      db.on("SELECT room_id FROM room_members", List.of("khac"));
      fails("ALREADY_IN_ROOM", () -> join(null));
    }

    @Test
    void phongDay() {
      room("WAITING", null, 2);
      fails("ROOM_FULL", () -> join(null));
    }

    @Test
    void biMoiRaBR12() {
      db.on("SELECT status FROM room_members", List.of("KICKED"));
      fails("KICKED", () -> join(null));
    }

    @Test
    void taiKhoanBiKhoa() {
      db.on("SELECT status FROM users", "LOCKED");
      fails("UNAUTHENTICATED", () -> join(null));
    }

    @Test
    void matKhauPhongBR11() {
      room("WAITING", auth.bcrypt.encode("dung"), 20);
      fails("WRONG_PASSWORD", () -> join(null));
      fails("WRONG_PASSWORD", () -> join("sai"));
      assertTrue(db.writes.isEmpty());
      join("dung");
      assertTrue(db.wrote("INSERT INTO room_members"));
    }
  }

  @Nested
  class QuyenChuPhong {

    @Test
    void traoQuyen() {
      rooms.manage(1, "R", "TRANSFER_HOST", 2, u -> true);
      assertEquals(List.of(2L, "R"), db.writes("SET host_user_id").get(0).args());
    }

    @Test
    void moiRa() {
      assertEquals(2L, rooms.manage(1, "R", "KICK_MEMBER", 2, u -> true).kicked());
      assertTrue(db.wrote("status='KICKED'"));
    }

    @Test
    void khongPhaiChuPhong() {
      fails("FORBIDDEN", () -> rooms.manage(2, "R", "KICK_MEMBER", 1, u -> true));
    }

    @Test
    void khongChonChinhMinhHoacNguoiNgoai() {
      fails("INVALID_HOST_TARGET", () -> rooms.manage(1, "R", "KICK_MEMBER", 1, u -> true));
      fails("INVALID_HOST_TARGET", () -> rooms.manage(1, "R", "KICK_MEMBER", 99, u -> true));
    }

    @Test
    void khongTraoChoNguoiOffline() {
      fails("INVALID_HOST_TARGET", () -> rooms.manage(1, "R", "TRANSFER_HOST", 2, u -> false));
    }

    @Test
    void khongTraoChoKhach() {
      db.on("SELECT is_guest FROM users", true);
      fails("INVALID_HOST_TARGET", () -> rooms.manage(1, "R", "TRANSFER_HOST", 2, u -> true));
    }
  }

  @Nested
  class RoiPhongBR07 {

    @Test
    void chuRoiThiChuyenChoNguoiVaoSomNhatDangOnline() {
      var c = rooms.leave(1, "R", u -> u == 3);
      assertFalse(c.closed());
      assertEquals(3L, db.writes("SET host_user_id").get(0).args().get(0));
    }

    @Test
    void khongConAiPhuHopThiDongPhong() {
      assertTrue(rooms.leave(1, "R", u -> false).closed());
      assertTrue(db.wrote("status='CLOSED'"));
    }

    @Test
    void thanhVienRoiKhongDoiChu() {
      assertFalse(rooms.leave(2, "R", u -> true).closed());
      assertFalse(db.wrote("host_user_id"));
    }

    @Test
    void nguoiNgoaiRoiThiKhongGhiGi() {
      rooms.leave(99, "R", u -> true);
      assertTrue(db.writes.isEmpty());
    }
  }

  @Nested
  @DisplayName("Người 3 - Cấu hình trận (BR06)")
  class CauHinh {

    @BeforeEach
    void sets() {
      db.on("From quiz_sets", List.of("De"));
    }

    @Test
    void thanhCong() {
      rooms.updateConfig(1, "R", 10, 30_000, false, true);
      assertEquals(
        List.of(10L, 30_000, false, true, "R"),
        db.writes("update rooms").get(0).args()
      );
    }

    @Test
    void chiChuPhong() {
      fails("FORBIDDEN", () -> rooms.updateConfig(2, "R", 10, 30_000, false, null));
    }

    @Test
    void boDeKhongDungDuoc() {
      db.on("From quiz_sets", List.of());
      fails("INVALID_QUIZ_SET", () -> rooms.updateConfig(1, "R", 10, 30_000, false, null));
    }

    @ParameterizedTest
    @ValueSource(ints = { 5_000, 300_000 })
    void bienHopLe(int ms) {
      assertDoesNotThrow(() -> rooms.updateConfig(1, "R", 10, ms, null, null));
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, -1, 4_999, 300_001 })
    void thoiGianSai(int ms) {
      fails("BAD_REQUEST", () -> rooms.updateConfig(1, "R", 10, ms, null, null));
    }
  }

  @Test
  void maPhong() {
    assertEquals("ABC234", RoomService.code(json("{'roomCode':' abc234 '}")));
    for (String s : List.of(
      "{}",
      "{'roomCode':'ABC'}",
      "{'roomCode':'ABC-23'}",
      "{'roomCode':123456}"
    ))
      fails("BAD_REQUEST", () -> RoomService.code(json(s)));
  }

  @Test
  void thanhVienDich() {
    assertEquals(3, RoomService.target(json("{'targetUserId':3}")));
    for (String s : List.of(
      "{}",
      "{'targetUserId':0}",
      "{'targetUserId':'3'}",
      "{'targetUserId':1.5}"
    ))
      fails("BAD_REQUEST", () -> RoomService.target(json(s)));
  }

  @Nested
  class ChatPhongCho {

    String content(String raw) {
      return RoomService.chatContent(Fixtures.JSON.createObjectNode().put("content", raw));
    }

    @Test
    void boKhoangTrangHaiDau() {
      assertEquals("Xin chào", content("  Xin chào \t"));
    }

    @Test
    void doDaiT4T5() {
      fails("BAD_REQUEST", () -> content("   "));
      assertEquals(300, content("a".repeat(300)).length());
      fails("BAD_REQUEST", () -> content("a".repeat(301)));
      String emoji = "😀".repeat(300); // 600 đơn vị UTF-16 nhưng 300 ký tự
      assertEquals(emoji, content(emoji));
      fails("BAD_REQUEST", () -> content("😀".repeat(301)));
    }

    @Test
    void kyTuDieuKhien() {
      fails("BAD_REQUEST", () -> content("a\u0000b"));
      fails("BAD_REQUEST", () -> content("dòng 1\ndòng 2"));
    }

    @Test
    void thieuNoiDung() {
      fails("BAD_REQUEST", () -> RoomService.chatContent(json("{}")));
    }

    @Test
    void guiThanhCongLuuRoiTraVe() {
      db.on("SELECT display_name FROM room_members", List.of("An"));
      db.on("LAST_INSERT_ID", 125L);
      var sent = rooms.sendChat(1, "R", "<script>alert(1)</script>");
      assertEquals(
        Arrays.asList("R", 1L, "<script>alert(1)</script>", java.sql.Timestamp.from(NOW)),
        db.writes("INSERT INTO room_messages").get(0).args()
      );
      assertEquals(
        new RoomService.ChatMessage(125, "R", 1, "An", "<script>alert(1)</script>", NOW.toString()),
        sent.message()
      );
      assertEquals(List.of(1L, 2L), sent.recipients());
    }

    @Test
    void nguoiNgoaiBiTuChoiT3() {
      db.on("SELECT display_name FROM room_members", List.of());
      fails("FORBIDDEN", () -> rooms.sendChat(9, "R", "x"));
      assertFalse(db.wrote("room_messages"));
    }

    @Test
    void phongDangChoiT12() {
      room("PLAYING", null, 20);
      db.on("SELECT display_name FROM room_members", List.of("An"));
      fails("ROOM_NOT_WAITING", () -> rooms.sendChat(1, "R", "x"));
      assertFalse(db.wrote("room_messages"));
    }

    @Test
    void lichSuTuCuDenMoiT10() {
      db.on(
        "FROM room_messages m",
        List.of(
          FakeDb.row(
            "id",
            3L,
            "user_id",
            2L,
            "display_name",
            "Bình",
            "content",
            "c",
            "sent_at",
            java.sql.Timestamp.from(NOW.plusSeconds(2))
          ),
          FakeDb.row(
            "id",
            2L,
            "user_id",
            1L,
            "display_name",
            null,
            "content",
            "b",
            "sent_at",
            java.sql.Timestamp.from(NOW.plusSeconds(1))
          ),
          FakeDb.row(
            "id",
            1L,
            "user_id",
            1L,
            "display_name",
            "An",
            "content",
            "a",
            "sent_at",
            java.time.LocalDateTime.ofInstant(NOW, java.time.ZoneOffset.UTC)
          )
        )
      );
      var list = rooms.recentChat("R");
      assertEquals(List.of(1L, 2L, 3L), list.stream().map(RoomService.ChatMessage::id).toList());
      assertEquals(NOW.toString(), list.get(0).sentAt());
      assertEquals("Người chơi", list.get(1).displayName());
    }

    @Test
    void lichSuGioiHan50Tin() {
      db.answer("FROM room_messages m", args -> {
        assertEquals("R", args[0]);
        return List.of();
      });
      assertTrue(rooms.recentChat("R").isEmpty());
    }
  }
}
