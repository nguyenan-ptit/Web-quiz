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
    db.on(
      "FROM user_sessions",
      List.of(
        FakeDb.row(
          "id",
          "s",
          "user_id",
          id,
          "display_name",
          name,
          "is_guest",
          guest,
          "role",
          "USER",
          "expires_at",
          Timestamp.from(NOW.plusSeconds(60))
        )
      )
    );
  }

  @Test
  void tokenHopLe() {
    session(7, "An", false);
    assertEquals(7, auth.fromHeader("Bearer " + TOKEN).userId());
  }

  @Test
  void thieuHoacSaiTokenBiTuChoi() {
    fails("UNAUTHENTICATED", () -> auth.fromHeader(null));
    fails("UNAUTHENTICATED", () -> auth.fromHeader("Basic " + TOKEN));
    fails("UNAUTHENTICATED", () -> auth.authenticate("ngan"));
    fails("UNAUTHENTICATED", () -> auth.authenticate("x".repeat(129)));
  }

  @Test
  void phienHetHanBiTuChoi() {
    db.on("FROM user_sessions", List.of());
    fails("UNAUTHENTICATED", () -> auth.authenticate(TOKEN));
  }

  @Test
  void traCuuBangHashKhongBangTokenTho() {
    db.answer("FROM user_sessions", args -> {
      assertArrayEquals(AuthService.hash(TOKEN), (byte[]) args[0]);
      return List.of();
    });
    fails("UNAUTHENTICATED", () -> auth.authenticate(TOKEN));
  }

  @Test
  void khachDuocCapPhienVaChiLuuHash() {
    session(9, "Khách", true);
    db.on("LAST_INSERT_ID", 9L);
    var login = auth.guest("  Khách ");
    assertTrue(login.user().isGuest());
    assertEquals("Khách", db.writes("INSERT INTO users").get(0).args().get(0));
    var args = db.writes("INSERT INTO user_sessions").get(0).args();
    assertFalse(args.contains(login.token()));
    assertArrayEquals(AuthService.hash(login.token()), (byte[]) args.get(2));
  }

  @Test
  void dangNhapDungMatKhau() {
    session(4, "Huy", false);
    db.on(
      "FROM users WHERE username",
      List.of(FakeDb.row("id", 4L, "password_hash", auth.bcrypt.encode("dung")))
    );
    assertEquals(4, auth.login("huy", "dung").user().userId());
  }

  @Test
  void saiMatKhauVaSaiTenBaoLoiGiongNhau() {
    db.on(
      "FROM users WHERE username",
      List.of(FakeDb.row("id", 4L, "password_hash", auth.bcrypt.encode("dung")))
    );
    String a = fails("UNAUTHENTICATED", () -> auth.login("huy", "sai")).getMessage();
    db.on("FROM users WHERE username", List.of());
    assertEquals(a, fails("UNAUTHENTICATED", () -> auth.login("khongco", "sai")).getMessage());
    assertFalse(db.wrote("user_sessions"));
  }

  @Test
  void thongTinThieuHoacQuaDai() {
    fails("BAD_REQUEST", () -> auth.login(null, "x"));
    fails("BAD_REQUEST", () -> auth.login("huy", null));
    fails("BAD_REQUEST", () -> auth.login("huy", "á".repeat(37)));
  }

  @Test
  void dangKyThanhCongVaTuDangNhap() {
    session(12, "Minh Anh", false);
    db.on("WHERE username=? OR email=?", List.of());
    db.on("LAST_INSERT_ID", 12L);
    var login = auth.register(" Minh_Anh ", " MA@Example.com ", " Minh  Anh ", "matkhau123");
    assertEquals(12, login.user().userId());
    var args = db.writes("INSERT INTO users").get(0).args();
    assertEquals(List.of("minh_anh", "ma@example.com"), args.subList(0, 2));
    assertTrue(auth.bcrypt.matches("matkhau123", (String) args.get(2)));
    assertEquals("Minh Anh", args.get(3));
    assertTrue(db.wrote("INSERT INTO user_sessions"));
  }

  @Test
  void dangKyTrungTenHoacEmail() {
    db.on("WHERE username=? OR email=?", List.of(FakeDb.row("username", "huy", "email", "x@y.z")));
    assertTrue(
      fails("CONFLICT", () -> auth.register("HUY", "a@b.c", "Huy", "matkhau123"))
        .getMessage()
        .contains("Tên đăng nhập")
    );
    db.on("WHERE username=? OR email=?", List.of(FakeDb.row("username", "khac", "email", "a@b.c")));
    assertTrue(
      fails("CONFLICT", () -> auth.register("huy", "A@b.c", "Huy", "matkhau123"))
        .getMessage()
        .contains("Email")
    );
    assertFalse(db.wrote("INSERT"));
  }

  @Test
  void dangKyDuLieuSai() {
    fails("BAD_REQUEST", () -> auth.register("ab", "a@b.c", "Huy", "matkhau123"));
    fails("BAD_REQUEST", () -> auth.register("huy vu", "a@b.c", "Huy", "matkhau123"));
    fails("BAD_REQUEST", () -> auth.register("huy", "khongphaiemail", "Huy", "matkhau123"));
    fails("BAD_REQUEST", () -> auth.register("huy", "a@b.c", " ", "matkhau123"));
    fails("BAD_REQUEST", () -> auth.register("huy", "a@b.c", "Huy", "ngan"));
    fails("BAD_REQUEST", () -> auth.register("huy", "a@b.c", "Huy", "á".repeat(37)));
    assertTrue(db.writes.isEmpty());
  }

  @Test
  void dangXuatThuHoiPhien() {
    auth.logout(user(3));
    var w = db.writes("UPDATE user_sessions SET revoked_at").get(0);
    assertEquals("session-3", w.args().get(1));
  }
}
