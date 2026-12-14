package vn.quiz;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

  final AuthService auth;

  AuthController(AuthService auth) {
    this.auth = auth;
  }

  public record Guest(@NotBlank @Size(max = 200) String displayName) {}

  public record Credentials(
    @NotBlank @Size(max = 50) String username,
    @NotBlank @Size(max = 72) String password
  ) {}

  public record Registration(
    @NotBlank @Size(max = 50) String username,
    @NotBlank @Size(max = 254) String email,
    @NotBlank @Size(max = 200) String displayName,
    @NotBlank @Size(max = 72) String password
  ) {}

  @PostMapping("/register")
  Object register(@Valid @RequestBody Registration r) {
    return auth.register(r.username(), r.email(), r.displayName(), r.password());
  }

  @PostMapping("/logout")
  Object logout(@RequestHeader(value = "Authorization", required = false) String h) {
    auth.logout(auth.fromHeader(h));
    return Map.of("loggedOut", true);
  }

  @PostMapping("/guest")
  Object guest(@Valid @RequestBody Guest g) {
    return auth.guest(g.displayName());
  }

  @PostMapping("/login")
  Object login(@Valid @RequestBody Credentials c) {
    return auth.login(c.username(), c.password());
  }

  @GetMapping("/me")
  Object me(@RequestHeader(value = "Authorization", required = false) String h) {
    return auth.user(auth.fromHeader(h));
  }

  @RestControllerAdvice
  static class Errors {

    @ExceptionHandler(Problem.class)
    ResponseEntity<?> problem(Problem p) {
      int status = switch (p.code) {
        case "UNAUTHENTICATED" -> 401;
        case "FORBIDDEN" -> 403;
        case "NOT_FOUND" -> 404;
        case "CONFLICT" -> 409;
        default -> 400;
      };
      return ResponseEntity.status(status).body(Map.of("code", p.code, "message", p.getMessage()));
    }

    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    ResponseEntity<?> validation() {
      return ResponseEntity.badRequest().body(
        Map.of("code", "BAD_REQUEST", "message", "Vui lòng kiểm tra dữ liệu nhập.")
      );
    }
  }
}
