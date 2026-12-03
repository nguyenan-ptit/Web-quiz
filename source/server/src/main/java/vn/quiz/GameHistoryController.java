package vn.quiz;

import org.springframework.web.bind.annotation.*;

@RestController
public class GameHistoryController {
  private final AuthService auth;
  private final GameHistoryService history;

  GameHistoryController(AuthService auth, GameHistoryService history) {
    this.auth = auth;
    this.history = history;
  }

  @GetMapping("/api/games")
  Object list(
      @RequestHeader(value = "Authorization", required = false) String header,
      @RequestParam(defaultValue = "player") String role) {
    return history.list(auth.fromHeader(header), role);
  }

  @GetMapping("/api/games/{id}")
  Object detail(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable String id) {
    return history.getDetail(auth.fromHeader(header), id);
  }

  @GetMapping("/api/games/{id}/my-result")
  Object myResult(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable String id) {
    return history.getMyResult(auth.fromHeader(header), id);
  }

  @GetMapping("/api/leaderboard")
  Object leaderboard(@RequestHeader(value = "Authorization", required = false) String header) {
    auth.fromHeader(header);
    return history.leaderboard();
  }
}
