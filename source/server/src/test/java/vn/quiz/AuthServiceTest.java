package vn.quiz;

import static org.junit.jupiter.api.Assertions.*;
import static vn.quiz.Fixtures.*;
import java.sql.Timestamp;
import java.util.*;
import org.junit.jupiter.api.*;

@DisplayName("Người 1 - Đăng nhập và phiên")
class AuthServiceTest {
  static final String TOKEN = "t".repeat(43);
  final FakeDb db = new FakeDb();
  final AuthService auth = new AuthService(db, FakeDb.tx(), CLOCK);

  void session(long id, String name, boolean guest) {
    db.on("FROM user_sessions", List.of(FakeDb.row("id", "s", "user_id", id, "display_name", name,
        "is_guest", guest, "role", "USER", "expires_at", Timestamp.from(NOW.plusSeconds(60)))));
  }
  @Test void tokenHopLe() {
    session(7, "An", false);
    assertEquals(7, auth.fromHeader("Bearer " + TOKEN).userId());
  }
  @Test void thieuHoacSaiTokenBiTuChoi() {
    fails("UNAUTHENTICATED", () -> auth.fromHeader(null));
    fails("UNAUTHENTICATED", () -> auth.fromHeader("Basic " + TOKEN));
    fails("UNAUTHENTICATED", () -> auth.authenticate("ngan"));
    fails("UNAUTHENTICATED", () -> auth.authenticate("x".repeat(129)));
  }
  @Test void phienHetHanBiTuChoi() {
    db.on("FROM user_sessions", List.of());
    fails("UNAUTHENTICATED", () -> auth.authenticate(TOKEN));
  }
  @Test void traCuuBangHashKhongBangTokenTho() {
    db.answer("FROM user_sessions", args -> {
      assertArrayEquals(AuthService.hash(TOKEN), (byte[]) args[0]);
      return List.of();
    });
    fails("UNAUTHENTICATED", () -> auth.authenticate(TOKEN));
  }
  @Test void khachDuocCapPhienVaChiLuuHash() {
    session(9, "Khách", true);
    db.on("LAST_INSERT_ID", 9L);
    var login = auth.guest("  Khách ");
    assertTrue(login.user().isGuest());
    assertEquals("Khách", db.writes("INSERT INTO users").get(0).args().get(0));
    var args = db.writes("INSERT INTO user_sessions").get(0).args();
    assertFalse(args.contains(login.token()));
    assertArrayEquals(AuthService.hash(login.token()), (byte[]) args.get(2));
  }
  @Test void dangNhapDungMatKhau() {
    session(4, "Huy", false);
    db.on("FROM users WHERE username", List.of(FakeDb.row("id", 4L, "password_hash", auth.bcrypt.encode("dung"))));
    assertEquals(4, auth.login("huy", "dung").user().userId());
  }
  @Test void saiMatKhauVaSaiTenBaoLoiGiongNhau() {
    db.on("FROM users WHERE username", List.of(FakeDb.row("id", 4L, "password_hash", auth.bcrypt.encode("dung"))));
    String a = fails("UNAUTHENTICATED", () -> auth.login("huy", "sai")).getMessage();
    db.on("FROM users WHERE username", List.of());
    assertEquals(a, fails("UNAUTHENTICATED", () -> auth.login("khongco", "sai")).getMessage());
    assertFalse(db.wrote("user_sessions"));
  }
  @Test void thongTinThieuHoacQuaDai() {
    fails("BAD_REQUEST", () -> auth.login(null, "x"));
    fails("BAD_REQUEST", () -> auth.login("huy", null));
    fails("BAD_REQUEST", () -> auth.login("huy", "á".repeat(37)));
  }
}
