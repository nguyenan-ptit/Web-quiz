package vn.quiz;

import static org.junit.jupiter.api.Assertions.*;
import static vn.quiz.Fixtures.fails;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

@DisplayName("Người 1 - Tên hiển thị (BR03)")
class NamesTest {

  @Test
  void gopKhoangTrang() {
    assertEquals("Minh Anh", Names.display("  Minh    Anh "));
  }

  @Test
  void khongPhanBietHoaThuong() {
    assertEquals(Names.normalized("MINH  anh"), Names.normalized("Minh Anh"));
  }

  @Test
  void haiCachGoDauTiengVietLaMot() {
    assertEquals(Names.normalized("Vĩ"), Names.normalized("Vĩ"));
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = { "", "   ", "a\u0000b" })
  void tuChoiTenSai(String s) {
    fails("BAD_REQUEST", () -> Names.display(s));
  }

  @Test
  void gioiHan50KyTu() {
    assertEquals(50, Names.display("a".repeat(50)).length());
    fails("BAD_REQUEST", () -> Names.display("a".repeat(51)));
  }
}
