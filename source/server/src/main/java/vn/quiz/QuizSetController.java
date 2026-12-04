package vn.quiz;

import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
public class QuizSetController {
  private final AuthService auth;
  private final QuizSetService quizSets;

  QuizSetController(AuthService auth, QuizSetService quizSets) {
    this.auth = auth;
    this.quizSets = quizSets;
  }

  public record MoveRequest(int dir) {}
  public record ImportCsvRequest(String csv) {}

  @GetMapping("/api/quiz-sets")
  Object list(
      @RequestHeader(value = "Authorization", required = false) String header,
      @RequestParam(defaultValue = "mine") String scope) {
    return quizSets.list(auth.fromHeader(header), scope);
  }

  @GetMapping("/api/quiz-sets/{id}/questions")
  Object detail(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id) {
    return quizSets.getOwned(auth.fromHeader(header), id);
  }

  @PostMapping("/api/quiz-sets")
  Object create(
      @RequestHeader(value = "Authorization", required = false) String header,
      @RequestBody QuizSetService.SetInput body) {
    return quizSets.create(auth.fromHeader(header), body);
  }

  @PutMapping("/api/quiz-sets/{id}")
  Object update(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id,
      @RequestBody QuizSetService.SetInput body) {
    return quizSets.update(auth.fromHeader(header), id, body);
  }

  @DeleteMapping("/api/quiz-sets/{id}")
  Object remove(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id) {
    quizSets.softDelete(auth.fromHeader(header), id);
    return Map.of("deleted", true);
  }

  @PostMapping("/api/quiz-sets/{id}/copy")
  Object copy(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id) {
    return quizSets.copyPublic(auth.fromHeader(header), id);
  }

  @PostMapping("/api/quiz-sets/{id}/share")
  Object enableShare(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id) {
    return quizSets.enableShare(auth.fromHeader(header), id);
  }

  @DeleteMapping("/api/quiz-sets/{id}/share")
  Object disableShare(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id) {
    quizSets.disableShare(auth.fromHeader(header), id);
    return Map.of("shared", false);
  }

  @GetMapping("/api/shared/{code}")
  Object shared(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable String code) {
    return quizSets.getShared(auth.fromHeader(header), code);
  }

  @PostMapping("/api/shared/{code}/copy")
  Object copyShared(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable String code) {
    return quizSets.copyShared(auth.fromHeader(header), code);
  }

  @PostMapping("/api/quiz-sets/{id}/questions")
  Object addQuestion(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id,
      @RequestBody QuizSetService.QuestionInput body) {
    return quizSets.addQuestion(auth.fromHeader(header), id, body);
  }

  @PutMapping("/api/questions/{id}")
  Object updateQuestion(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id,
      @RequestBody QuizSetService.QuestionInput body) {
    return quizSets.updateQuestion(auth.fromHeader(header), id, body);
  }

  @DeleteMapping("/api/questions/{id}")
  Object deleteQuestion(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id) {
    quizSets.softDeleteQuestion(auth.fromHeader(header), id);
    return Map.of("deleted", true);
  }

  @PatchMapping("/api/questions/{id}/move")
  Object moveQuestion(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id,
      @RequestBody MoveRequest body) {
    return quizSets.moveQuestion(auth.fromHeader(header), id, body.dir());
  }

  @PostMapping("/api/quiz-sets/{id}/import")
  Object importCsv(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id,
      @RequestBody ImportCsvRequest body) {
    return quizSets.importCsv(auth.fromHeader(header), id, body == null ? null : body.csv());
  }

  @GetMapping("/api/quiz-sets/{id}/stats")
  Object stats(
      @RequestHeader(value = "Authorization", required = false) String header,
      @PathVariable long id) {
    return quizSets.stats(auth.fromHeader(header), id);
  }
}
