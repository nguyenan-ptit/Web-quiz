package vn.quiz;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.*;
import java.time.*;
import org.junit.jupiter.api.function.Executable;

final class Fixtures {

  static final Instant NOW = Instant.parse("2026-12-03T00:00:00Z");
  static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
  static final ObjectMapper JSON = new ObjectMapper();

  static AuthService.Identity user(long id) {
    return identity(id, false, "USER");
  }

  static AuthService.Identity guest(long id) {
    return identity(id, true, "USER");
  }

  static AuthService.Identity admin(long id) {
    return identity(id, false, "ADMIN");
  }

  private static AuthService.Identity identity(long id, boolean guest, String role) {
    return new AuthService.Identity(
      "session-" + id,
      id,
      "User" + id,
      guest,
      role,
      NOW.plusSeconds(3600)
    );
  }

  static JsonNode json(String s) {
    try {
      return JSON.readTree(s.replace('\'', '"'));
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  static Problem fails(String code, Executable action) {
    Problem p = assertThrows(Problem.class, action);
    assertEquals(code, p.code, p.getMessage());
    return p;
  }
}
