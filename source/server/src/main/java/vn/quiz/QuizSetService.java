package vn.quiz;

import static vn.quiz.Problem.require;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class QuizSetService {

  private static final Set<String> VISIBILITIES = Set.of("PRIVATE", "PUBLIC");
  private static final Set<String> QUESTION_TYPES = Set.of("SINGLE", "MULTIPLE", "TRUE_FALSE");

  public record ChoiceDto(long id, String content, int position, boolean isCorrect) {}

  public record QuestionDto(
    long id,
    long quizSetId,
    String type,
    String content,
    String imageUrl,
    Integer timeLimitMs,
    int points,
    String explanation,
    int position,
    List<ChoiceDto> choices
  ) {}

  public record QuizSetDto(
    long id,
    long ownerId,
    String title,
    String description,
    String visibility,
    String shareCode,
    Long copiedFromId,
    String deletedAt,
    String createdAt,
    String updatedAt,
    List<QuestionDto> questions
  ) {}

  public record QuizSetSummaryDto(
    long id,
    long ownerId,
    String ownerName,
    String title,
    String description,
    String visibility,
    Long copiedFromId,
    int questionCount,
    int playCount,
    String updatedAt
  ) {}

  public record QuestionStatDto(
    long questionId,
    int position,
    String content,
    String type,
    int attempts,
    double correctRate,
    double avgTimeMs,
    int timeoutCount
  ) {}

  public record QuizSetStatsDto(
    QuizSetSummaryDto set,
    int gameCount,
    int playerCount,
    double avgScore,
    List<QuestionStatDto> questions
  ) {}

  public record ImportResultDto(int added, List<String> errors, String retryCsv) {}

  public record ShareDto(String shareCode) {}

  /** Câu hỏi xem trước qua liên kết chia sẻ: không kèm lựa chọn để không lộ đáp án. */
  public record SharedQuestionDto(int position, String type, String content, int choiceCount) {}

  public record SharedSetDto(
    QuizSetSummaryDto set,
    boolean mine,
    List<SharedQuestionDto> questions
  ) {}

  public record SetInput(String title, String description, String visibility) {}

  public record ChoiceInput(String content, boolean isCorrect) {}

  public record QuestionInput(
    String type,
    String content,
    String imageUrl,
    Integer timeLimitMs,
    Integer points,
    String explanation,
    List<ChoiceInput> choices
  ) {}

  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  QuizSetService(JdbcTemplate db, TransactionTemplate tx, Clock clock) {
    this.db = db;
    this.tx = tx;
    this.clock = clock;
  }

  private Timestamp now() {
    return Timestamp.from(clock.instant());
  }

  private static String iso(Object v) {
    if (v == null) return null;
    if (v instanceof Timestamp ts) return ts.toInstant().toString();
    if (v instanceof LocalDateTime ldt) return ldt.toInstant(ZoneOffset.UTC).toString();
    return v.toString();
  }

  private static void requireAccount(AuthService.Identity actor) {
    require(!actor.isGuest(), "FORBIDDEN", "Khách không dùng được chức năng này.");
  }

  private static String cleanTitle(String raw) {
    require(raw != null, "BAD_REQUEST", "Tên bộ đề không được trống.");
    String t = raw.trim();
    require(!t.isEmpty() && t.length() <= 200, "BAD_REQUEST", "Tên bộ đề từ 1 đến 200 ký tự.");
    return t;
  }

  private static String cleanDescription(String raw) {
    if (raw == null) return null;
    String d = raw.trim();
    return d.isEmpty() ? null : d;
  }

  private static String cleanVisibility(String raw) {
    require(
      raw != null && VISIBILITIES.contains(raw),
      "BAD_REQUEST",
      "Chế độ hiển thị phải là PRIVATE hoặc PUBLIC."
    );
    return raw;
  }

  /** BR09: 2–6 lựa chọn; SINGLE/TRUE_FALSE đúng 1 đáp án; MULTIPLE ít nhất 1; points 10..1000. */
  public static QuestionInput validateQuestion(QuestionInput in) {
    require(in != null, "BAD_REQUEST", "Thiếu dữ liệu câu hỏi.");
    String type = in.type() == null ? "SINGLE" : in.type().trim().toUpperCase(Locale.ROOT);
    require(QUESTION_TYPES.contains(type), "BAD_REQUEST", "Loại câu hỏi không hợp lệ.");
    String content = in.content() == null ? "" : in.content().trim();
    require(!content.isEmpty(), "BAD_REQUEST", "Nội dung câu hỏi không được trống.");

    String imageUrl =
      in.imageUrl() == null || in.imageUrl().trim().isEmpty() ? null : in.imageUrl().trim();
    require(
      imageUrl == null || imageUrl.length() <= 500,
      "BAD_REQUEST",
      "Đường dẫn ảnh tối đa 500 ký tự."
    );

    Integer timeLimitMs = in.timeLimitMs();
    require(
      timeLimitMs == null || (timeLimitMs >= 5000 && timeLimitMs <= 300000),
      "BAD_REQUEST",
      "Thời gian mỗi câu từ 5 đến 300 giây."
    );

    int points = in.points() == null ? 100 : in.points();
    require(points >= 10 && points <= 1000, "BAD_REQUEST", "Điểm tối đa từ 10 đến 1000.");

    String explanation =
      in.explanation() == null || in.explanation().trim().isEmpty()
        ? null
        : in.explanation().trim();

    List<ChoiceInput> rawChoices = in.choices();
    require(
      rawChoices != null && rawChoices.size() >= 2 && rawChoices.size() <= 6,
      "BAD_REQUEST",
      "Mỗi câu có 2 đến 6 lựa chọn."
    );

    List<ChoiceInput> cleanedChoices = new ArrayList<>(rawChoices.size());
    int correctCount = 0;
    for (ChoiceInput c : rawChoices) {
      require(
        c != null && c.content() != null && !c.content().trim().isEmpty(),
        "BAD_REQUEST",
        "Lựa chọn không được để trống."
      );
      if (c.isCorrect()) correctCount++;
      cleanedChoices.add(new ChoiceInput(c.content().trim(), c.isCorrect()));
    }
    if ("TRUE_FALSE".equals(type)) {
      require(cleanedChoices.size() == 2, "BAD_REQUEST", "Câu đúng/sai có đúng 2 lựa chọn.");
      require(correctCount == 1, "BAD_REQUEST", "Câu này phải có đúng 1 đáp án đúng.");
    } else if ("SINGLE".equals(type)) {
      require(correctCount == 1, "BAD_REQUEST", "Câu này phải có đúng 1 đáp án đúng.");
    } else {
      require(correctCount >= 1, "BAD_REQUEST", "Câu nhiều đáp án cần ít nhất 1 đáp án đúng.");
    }

    return new QuestionInput(
      type,
      content,
      imageUrl,
      timeLimitMs,
      points,
      explanation,
      cleanedChoices
    );
  }

  public List<QuizSetSummaryDto> list(AuthService.Identity actor, String scope) {
    String s = scope == null ? "mine" : scope.trim().toLowerCase(Locale.ROOT);
    String where;
    Object[] args;
    switch (s) {
      case "mine" -> {
        requireAccount(actor);
        where = "s.deleted_at IS NULL AND s.owner_id = ?";
        args = new Object[] { actor.userId() };
      }
      case "public" -> {
        where = "s.deleted_at IS NULL AND s.visibility = 'PUBLIC'";
        args = new Object[] {};
      }
      case "selectable" -> {
        requireAccount(actor);
        where =
          "s.deleted_at IS NULL AND (s.owner_id = ? OR s.visibility = 'PUBLIC')" +
          " AND EXISTS (SELECT 1 FROM questions q WHERE q.quiz_set_id = s.id AND q.deleted_at IS NULL)";
        args = new Object[] { actor.userId() };
      }
      default -> throw new Problem(
        "BAD_REQUEST",
        "Tham số scope không hợp lệ (mine, public, selectable)."
      );
    }
    return querySummaries(where, args);
  }

  private List<QuizSetSummaryDto> querySummaries(String where, Object... args) {
    String sql =
      """
      SELECT s.id, s.owner_id, u.display_name AS owner_name, s.title, s.description,
             s.visibility, s.copied_from_id, s.updated_at,
             (SELECT COUNT(*) FROM questions q WHERE q.quiz_set_id = s.id AND q.deleted_at IS NULL) AS question_count,
             (SELECT COUNT(*) FROM games g WHERE g.quiz_set_id = s.id) AS play_count
      FROM quiz_sets s
      JOIN users u ON u.id = s.owner_id
      WHERE""" +
      " " +
      where +
      " ORDER BY s.updated_at DESC, s.id DESC";
    return db.query(
      sql,
      (rs, n) ->
        new QuizSetSummaryDto(
          rs.getLong("id"),
          rs.getLong("owner_id"),
          rs.getString("owner_name"),
          rs.getString("title"),
          rs.getString("description") == null ? "" : rs.getString("description"),
          rs.getString("visibility"),
          rs.getObject("copied_from_id") == null ? null : rs.getLong("copied_from_id"),
          rs.getInt("question_count"),
          rs.getInt("play_count"),
          iso(rs.getTimestamp("updated_at"))
        ),
      args
    );
  }

  public QuizSetDto getOwned(AuthService.Identity actor, long setId) {
    requireAccount(actor);
    requireOwnedSet(actor.userId(), setId);
    return loadSetWithQuestions(setId);
  }

  /**
   * Điểm bàn giao nội bộ cho Người 3 khi START_GAME:
   * kiểm tra bộ đề chưa xóa, có ít nhất 1 câu và người yêu cầu là chủ sở hữu hoặc bộ đề PUBLIC.
   */
  public QuizSetDto loadPlayableQuizSet(long requesterId, long setId) {
    var rows = db.queryForList(
      "SELECT owner_id, visibility FROM quiz_sets WHERE id = ? AND deleted_at IS NULL",
      setId
    );
    require(!rows.isEmpty(), "NOT_FOUND", "Không tìm thấy bộ đề.");
    long ownerId = ((Number) rows.get(0).get("owner_id")).longValue();
    String visibility = (String) rows.get(0).get("visibility");
    require(
      ownerId == requesterId || "PUBLIC".equals(visibility),
      "FORBIDDEN",
      "Bạn không có quyền sử dụng bộ đề này."
    );
    QuizSetDto set = loadSetWithQuestions(setId);
    require(!set.questions().isEmpty(), "BAD_REQUEST", "Bộ đề chưa có câu hỏi nào.");
    return set;
  }

  public QuizSetDto create(AuthService.Identity actor, SetInput in) {
    requireAccount(actor);
    require(in != null, "BAD_REQUEST", "Thiếu thông tin bộ đề.");
    String title = cleanTitle(in.title());
    String desc = cleanDescription(in.description());
    String vis = cleanVisibility(in.visibility() == null ? "PRIVATE" : in.visibility());
    long id = tx.execute(s -> {
      db.update(
        "INSERT INTO quiz_sets(owner_id, title, description, visibility) VALUES (?, ?, ?, ?)",
        actor.userId(),
        title,
        desc,
        vis
      );
      return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    });
    return loadSetWithQuestions(id);
  }

  public QuizSetDto update(AuthService.Identity actor, long setId, SetInput in) {
    requireAccount(actor);
    require(in != null, "BAD_REQUEST", "Thiếu thông tin bộ đề.");
    String title = cleanTitle(in.title());
    String desc = cleanDescription(in.description());
    String vis = cleanVisibility(in.visibility());
    tx.executeWithoutResult(s -> {
      requireOwnedSet(actor.userId(), setId);
      db.update(
        "UPDATE quiz_sets SET title = ?, description = ?, visibility = ?, updated_at = ? WHERE id = ?",
        title,
        desc,
        vis,
        now(),
        setId
      );
    });
    return loadSetWithQuestions(setId);
  }

  public void softDelete(AuthService.Identity actor, long setId) {
    requireAccount(actor);
    tx.executeWithoutResult(s -> {
      requireOwnedSet(actor.userId(), setId);
      db.update(
        "UPDATE quiz_sets SET deleted_at = ? WHERE id = ? AND deleted_at IS NULL",
        now(),
        setId
      );
    });
  }

  public QuizSetSummaryDto copyPublic(AuthService.Identity actor, long sourceId) {
    return copyFrom(
      actor,
      "id = ? AND visibility = 'PUBLIC'",
      sourceId,
      "Chỉ sao chép được bộ đề công khai."
    );
  }

  /** Bật chia sẻ bằng liên kết; gọi lại khi đã bật thì giữ nguyên liên kết cũ. */
  public ShareDto enableShare(AuthService.Identity actor, long setId) {
    requireAccount(actor);
    return tx.execute(s -> {
      requireOwnedSet(actor.userId(), setId);
      String current = db.queryForObject(
        "SELECT share_code FROM quiz_sets WHERE id = ? FOR UPDATE",
        String.class,
        setId
      );
      if (current != null) return new ShareDto(current);
      for (int attempt = 0; ; attempt++) {
        String code = newShareCode();
        try {
          db.update("UPDATE quiz_sets SET share_code = ? WHERE id = ?", code, setId);
          return new ShareDto(code);
        } catch (org.springframework.dao.DuplicateKeyException clash) {
          require(attempt < 4, "BAD_REQUEST", "Không tạo được mã chia sẻ, vui lòng thử lại.");
        }
      }
    });
  }

  /** Tắt chia sẻ: liên kết cũ hết hiệu lực ngay; bật lại sẽ tạo liên kết mới. */
  public void disableShare(AuthService.Identity actor, long setId) {
    requireAccount(actor);
    tx.executeWithoutResult(s -> {
      requireOwnedSet(actor.userId(), setId);
      db.update("UPDATE quiz_sets SET share_code = NULL WHERE id = ?", setId);
    });
  }

  public SharedSetDto getShared(AuthService.Identity actor, String code) {
    long setId = requireSharedSet(code);
    QuizSetSummaryDto summary = querySummaries("s.id = ?", setId).get(0);
    List<SharedQuestionDto> questions = loadQuestionsForSet(setId)
      .stream()
      .map(q -> new SharedQuestionDto(q.position(), q.type(), q.content(), q.choices().size()))
      .toList();
    return new SharedSetDto(summary, summary.ownerId() == actor.userId(), questions);
  }

  public QuizSetSummaryDto copyShared(AuthService.Identity actor, String code) {
    return copyFrom(
      actor,
      "share_code = ?",
      normalizeShareCode(code),
      "Mã bộ đề không tồn tại hoặc đã bị tắt chia sẻ."
    );
  }

  private static final String SHARE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

  private String newShareCode() {
    StringBuilder b = new StringBuilder(8);
    for (int i = 0; i < 8; i++) b.append(
      SHARE_ALPHABET.charAt(random.nextInt(SHARE_ALPHABET.length()))
    );
    return b.toString();
  }

  /** Mã chia sẻ không phân biệt hoa thường; trả về dạng chuẩn (chữ hoa). */
  static String normalizeShareCode(String raw) {
    String code = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
    require(
      code.matches("[A-HJ-NP-Z2-9]{8}"),
      "NOT_FOUND",
      "Mã bộ đề không tồn tại hoặc đã bị tắt chia sẻ."
    );
    return code;
  }

  private long requireSharedSet(String raw) {
    String code = normalizeShareCode(raw);
    List<Long> ids = db.queryForList(
      "SELECT id FROM quiz_sets WHERE share_code = ? AND deleted_at IS NULL",
      Long.class,
      code
    );
    require(!ids.isEmpty(), "NOT_FOUND", "Mã bộ đề không tồn tại hoặc đã bị tắt chia sẻ.");
    return ids.get(0);
  }

  private QuizSetSummaryDto copyFrom(
    AuthService.Identity actor,
    String where,
    Object key,
    String notFound
  ) {
    requireAccount(actor);
    long newSetId = tx.execute(s -> {
      var rows = db.queryForList(
        "SELECT id, title, description FROM quiz_sets WHERE deleted_at IS NULL AND " + where,
        key
      );
      require(!rows.isEmpty(), "NOT_FOUND", notFound);
      long sourceId = ((Number) rows.get(0).get("id")).longValue();
      String srcTitle = (String) rows.get(0).get("title");
      String srcDesc = (String) rows.get(0).get("description");
      String newTitle = srcTitle + " (bản sao)";
      if (newTitle.length() > 200) newTitle = newTitle.substring(0, 200);

      db.update(
        "INSERT INTO quiz_sets(owner_id, title, description, visibility, copied_from_id) VALUES (?, ?, ?, 'PRIVATE', ?)",
        actor.userId(),
        newTitle,
        srcDesc,
        sourceId
      );
      long createdId = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);

      QuizSetDto src = loadSetWithQuestions(sourceId);
      int pos = 1;
      for (QuestionDto q : src.questions()) {
        db.update(
          "INSERT INTO questions(quiz_set_id, type, content, image_url, time_limit_ms, points, explanation, position) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
          createdId,
          q.type(),
          q.content(),
          q.imageUrl(),
          q.timeLimitMs(),
          q.points(),
          q.explanation(),
          pos++
        );
        long newQid = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        for (ChoiceDto c : q.choices()) {
          db.update(
            "INSERT INTO choices(question_id, content, position, is_correct) VALUES (?, ?, ?, ?)",
            newQid,
            c.content(),
            c.position(),
            c.isCorrect()
          );
        }
      }
      return createdId;
    });
    return querySummaries("s.id = ?", newSetId).get(0);
  }

  public QuestionDto addQuestion(AuthService.Identity actor, long setId, QuestionInput raw) {
    requireAccount(actor);
    QuestionInput in = validateQuestion(raw);
    long qid = tx.execute(s -> {
      requireOwnedSet(actor.userId(), setId);
      Integer maxPos = db.queryForObject(
        "SELECT COALESCE(MAX(position), 0) FROM questions WHERE quiz_set_id = ? AND deleted_at IS NULL",
        Integer.class,
        setId
      );
      int nextPos = (maxPos == null ? 0 : maxPos) + 1;
      db.update(
        "INSERT INTO questions(quiz_set_id, type, content, image_url, time_limit_ms, points, explanation, position) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
        setId,
        in.type(),
        in.content(),
        in.imageUrl(),
        in.timeLimitMs(),
        in.points(),
        in.explanation(),
        nextPos
      );
      long id = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
      insertChoices(id, in.choices());
      touchSet(setId);
      return id;
    });
    return loadSingleQuestion(qid);
  }

  public QuestionDto updateQuestion(
    AuthService.Identity actor,
    long questionId,
    QuestionInput raw
  ) {
    requireAccount(actor);
    QuestionInput in = validateQuestion(raw);
    tx.executeWithoutResult(s -> {
      long setId = requireOwnedQuestion(actor.userId(), questionId);
      db.update(
        "UPDATE questions SET type = ?, content = ?, image_url = ?, time_limit_ms = ?, points = ?, explanation = ?, updated_at = ? WHERE id = ?",
        in.type(),
        in.content(),
        in.imageUrl(),
        in.timeLimitMs(),
        in.points(),
        in.explanation(),
        now(),
        questionId
      );
      db.update("DELETE FROM choices WHERE question_id = ?", questionId);
      insertChoices(questionId, in.choices());
      touchSet(setId);
    });
    return loadSingleQuestion(questionId);
  }

  public void softDeleteQuestion(AuthService.Identity actor, long questionId) {
    requireAccount(actor);
    tx.executeWithoutResult(s -> {
      long setId = requireOwnedQuestion(actor.userId(), questionId);
      db.update(
        "UPDATE questions SET deleted_at = ? WHERE id = ? AND deleted_at IS NULL",
        now(),
        questionId
      );
      renumberQuestions(setId);
      touchSet(setId);
    });
  }

  public QuizSetDto moveQuestion(AuthService.Identity actor, long questionId, int dir) {
    requireAccount(actor);
    require(dir == -1 || dir == 1, "BAD_REQUEST", "Hướng di chuyển phải là -1 hoặc 1.");
    long setId = tx.execute(s -> {
      long sid = requireOwnedQuestion(actor.userId(), questionId);
      List<Long> ids = db.queryForList(
        "SELECT id FROM questions WHERE quiz_set_id = ? AND deleted_at IS NULL ORDER BY position, id",
        Long.class,
        sid
      );
      int idx = ids.indexOf(questionId);
      int targetIdx = idx + dir;
      if (idx >= 0 && targetIdx >= 0 && targetIdx < ids.size()) {
        Collections.swap(ids, idx, targetIdx);
        for (int i = 0; i < ids.size(); i++) {
          db.update("UPDATE questions SET position = ? WHERE id = ?", i + 1, ids.get(i));
        }
        touchSet(sid);
      }
      return sid;
    });
    return loadSetWithQuestions(setId);
  }

  public ImportResultDto importCsv(AuthService.Identity actor, long setId, String csv) {
    requireAccount(actor);
    require(csv != null && !csv.isBlank(), "BAD_REQUEST", "Nội dung CSV không được trống.");
    return tx.execute(s -> {
      requireOwnedSet(actor.userId(), setId);
      Integer maxPos = db.queryForObject(
        "SELECT COALESCE(MAX(position), 0) FROM questions WHERE quiz_set_id = ? AND deleted_at IS NULL",
        Integer.class,
        setId
      );
      int nextPos = (maxPos == null ? 0 : maxPos) + 1;

      List<CsvRow> rows = parseCsv(csv);
      List<String> errors = new ArrayList<>();
      List<String> retryRows = new ArrayList<>();
      int added = 0;
      int headerCols = 0;
      for (int r = 0; r < rows.size(); r++) {
        CsvRow row = rows.get(r);
        if (r == 0 && "type".equalsIgnoreCase(row.cols().get(0))) {
          headerCols = row.cols().size();
          retryRows.add(row.source());
          continue;
        }
        try {
          QuestionInput q = csvQuestion(row.cols(), headerCols);
          db.update(
            "INSERT INTO questions(quiz_set_id, type, content, image_url, time_limit_ms, points, explanation, position) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            setId,
            q.type(),
            q.content(),
            null,
            q.timeLimitMs(),
            q.points(),
            q.explanation(),
            nextPos++
          );
          long qid = db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
          insertChoices(qid, q.choices());
          added++;
        } catch (Problem p) {
          errors.add("Dòng " + row.line() + ": " + p.getMessage());
          retryRows.add(row.source());
        }
      }
      if (added > 0) touchSet(setId);
      return new ImportResultDto(
        added,
        errors,
        errors.isEmpty() ? "" : String.join("\n", retryRows)
      );
    });
  }

  public QuizSetStatsDto stats(AuthService.Identity actor, long setId) {
    requireAccount(actor);
    requireOwnedSet(actor.userId(), setId);
    QuizSetSummaryDto summary = querySummaries("s.id = ?", setId).get(0);

    var gameAgg = db.queryForMap(
      """
      SELECT COUNT(DISTINCT g.id) AS game_count,
             COUNT(gp.id) AS player_count,
             COALESCE(AVG(gp.total_score), 0) AS avg_score
      FROM games g
      LEFT JOIN game_players gp ON gp.game_id = g.id
      WHERE g.quiz_set_id = ? AND g.status <> 'CANCELLED'
      """,
      setId
    );

    List<QuestionStatDto> questionStats = db.query(
      """
      SELECT q.id AS question_id, q.position, q.content, q.type,
             COUNT(pr.id) AS attempts,
             COALESCE(SUM(pr.status = 'CORRECT'), 0) AS correct_cnt,
             COALESCE(SUM(pr.status = 'TIMEOUT'), 0) AS timeout_cnt,
             COALESCE(AVG(TIMESTAMPDIFF(MICROSECOND, pr.started_at, pr.answered_at)) / 1000, 0) AS avg_time_ms
      FROM questions q
      LEFT JOIN game_questions gq ON gq.source_question_id = q.id
      LEFT JOIN games g ON g.id = gq.game_id AND g.status <> 'CANCELLED'
      LEFT JOIN player_rounds pr ON pr.game_question_id = gq.id AND pr.game_id = g.id
                                 AND pr.status NOT IN ('ACTIVE', 'CANCELLED')
      WHERE q.quiz_set_id = ? AND q.deleted_at IS NULL
      GROUP BY q.id, q.position, q.content, q.type
      ORDER BY q.position, q.id
      """,
      (rs, n) -> {
        int attempts = rs.getInt("attempts");
        int correct = rs.getInt("correct_cnt");
        return new QuestionStatDto(
          rs.getLong("question_id"),
          rs.getInt("position"),
          rs.getString("content"),
          rs.getString("type"),
          attempts,
          attempts == 0 ? 0.0 : (double) correct / attempts,
          rs.getDouble("avg_time_ms"),
          rs.getInt("timeout_cnt")
        );
      },
      setId
    );

    return new QuizSetStatsDto(
      summary,
      ((Number) gameAgg.get("game_count")).intValue(),
      ((Number) gameAgg.get("player_count")).intValue(),
      ((Number) gameAgg.get("avg_score")).doubleValue(),
      questionStats
    );
  }

  private record CsvRow(int line, List<String> cols, String source) {}

  /** Tách CSV theo RFC 4180: ô trong ngoặc kép được chứa dấu phẩy, xuống dòng và "" (dấu ngoặc kép). */
  private static List<CsvRow> parseCsv(String csv) {
    List<CsvRow> rows = new ArrayList<>();
    List<String> cols = new ArrayList<>();
    StringBuilder cell = new StringBuilder();
    boolean quoted = false;
    int line = 1;
    int rowLine = 1;
    int rowStart = 0;
    String text = csv.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n') + "\n";
    for (int i = 0; i < text.length(); i++) {
      char ch = text.charAt(i);
      if (ch == '\n') line++;
      if (quoted) {
        if (ch != '"') {
          cell.append(ch);
        } else if (text.charAt(i + 1) == '"') {
          cell.append('"');
          i++;
        } else {
          quoted = false;
        }
      } else if (ch == '"' && cell.toString().isBlank()) {
        cell.setLength(0);
        quoted = true;
      } else if (ch == ',' || ch == '\n') {
        cols.add(cell.toString().trim());
        cell.setLength(0);
        if (ch == '\n') {
          if (cols.stream().anyMatch(c -> !c.isEmpty())) rows.add(
            new CsvRow(rowLine, cols, text.substring(rowStart, i))
          );
          rowStart = i + 1;
          cols = new ArrayList<>();
          rowLine = line;
        }
      } else {
        cell.append(ch);
      }
    }
    require(!quoted, "BAD_REQUEST", "Dòng " + rowLine + ": thiếu dấu ngoặc kép đóng.");
    return rows;
  }

  /** type,content,lựa chọn…,correct,timeSec,points,explanation: bốn cột cuối cố định, số lựa chọn thay đổi. */
  private static QuestionInput csvQuestion(List<String> cols, int headerCols) {
    require(cols.size() >= 8, "BAD_REQUEST", "Thiếu cột dữ liệu.");
    require(
      headerCols == 0 || cols.size() <= headerCols,
      "BAD_REQUEST",
      "Nhiều cột hơn dòng tiêu đề; nội dung có dấu phẩy phải đặt trong ngoặc kép."
    );
    String rawType = cols.get(0).toUpperCase(Locale.ROOT);
    String type = QUESTION_TYPES.contains(rawType) ? rawType : "SINGLE";
    // Câu đúng/sai luôn có 2 lựa chọn, nên dòng được bảng tính đệm thêm ô trống ở cuối vẫn đọc được.
    int correctIdx = "TRUE_FALSE".equals(type) && !cols.get(4).isEmpty() ? 4 : cols.size() - 4;

    int choiceEnd = correctIdx;
    while (choiceEnd > 2 && cols.get(choiceEnd - 1).isEmpty()) choiceEnd--;
    int choiceCount = choiceEnd - 2;

    Set<Integer> correct = new HashSet<>();
    for (String part : cols.get(correctIdx).split("\\|", -1)) {
      Integer n = csvInt(part.trim(), "Cột đáp án đúng");
      require(
        n != null && n >= 1 && n <= choiceCount,
        "BAD_REQUEST",
        "Cột đáp án đúng phải là số từ 1 đến " + choiceCount + "."
      );
      correct.add(n);
    }
    List<ChoiceInput> choices = new ArrayList<>();
    for (int i = 2; i < choiceEnd; i++) {
      choices.add(new ChoiceInput(cols.get(i), correct.contains(i - 1)));
    }
    Integer timeSec = csvInt(cols.get(correctIdx + 1), "Cột thời gian");
    require(
      timeSec == null || (timeSec >= 5 && timeSec <= 300),
      "BAD_REQUEST",
      "Thời gian mỗi câu từ 5 đến 300 giây."
    );
    Integer points = csvInt(cols.get(correctIdx + 2), "Cột điểm");
    return validateQuestion(
      new QuestionInput(
        type,
        cols.get(1),
        null,
        timeSec == null ? null : timeSec * 1000,
        points,
        cols.get(correctIdx + 3),
        choices
      )
    );
  }

  private static Integer csvInt(String raw, String label) {
    if (raw.isEmpty()) return null;
    require(raw.matches("[0-9]{1,6}"), "BAD_REQUEST", label + " phải là số nguyên hợp lệ.");
    return Integer.parseInt(raw);
  }

  private void requireOwnedSet(long userId, long setId) {
    var rows = db.queryForList(
      "SELECT owner_id FROM quiz_sets WHERE id = ? AND deleted_at IS NULL",
      setId
    );
    require(!rows.isEmpty(), "NOT_FOUND", "Không tìm thấy bộ đề.");
    long ownerId = ((Number) rows.get(0).get("owner_id")).longValue();
    require(ownerId == userId, "FORBIDDEN", "Chỉ chủ sở hữu được thao tác bộ đề này (BR08).");
  }

  private long requireOwnedQuestion(long userId, long questionId) {
    var rows = db.queryForList(
      """
      SELECT q.quiz_set_id, s.owner_id
      FROM questions q
      JOIN quiz_sets s ON s.id = q.quiz_set_id
      WHERE q.id = ? AND q.deleted_at IS NULL AND s.deleted_at IS NULL
      """,
      questionId
    );
    require(!rows.isEmpty(), "NOT_FOUND", "Không tìm thấy câu hỏi.");
    long ownerId = ((Number) rows.get(0).get("owner_id")).longValue();
    require(ownerId == userId, "FORBIDDEN", "Chỉ chủ sở hữu được thao tác bộ đề này (BR08).");
    return ((Number) rows.get(0).get("quiz_set_id")).longValue();
  }

  private void insertChoices(long questionId, List<ChoiceInput> choices) {
    for (int i = 0; i < choices.size(); i++) {
      ChoiceInput c = choices.get(i);
      db.update(
        "INSERT INTO choices(question_id, content, position, is_correct) VALUES (?, ?, ?, ?)",
        questionId,
        c.content(),
        i + 1,
        c.isCorrect()
      );
    }
  }

  private void renumberQuestions(long setId) {
    List<Long> ids = db.queryForList(
      "SELECT id FROM questions WHERE quiz_set_id = ? AND deleted_at IS NULL ORDER BY position, id",
      Long.class,
      setId
    );
    for (int i = 0; i < ids.size(); i++) {
      db.update("UPDATE questions SET position = ? WHERE id = ?", i + 1, ids.get(i));
    }
  }

  private void touchSet(long setId) {
    db.update("UPDATE quiz_sets SET updated_at = ? WHERE id = ?", now(), setId);
  }

  private QuizSetDto loadSetWithQuestions(long setId) {
    var row = db.queryForMap(
      "SELECT id, owner_id, title, description, visibility, share_code, copied_from_id, deleted_at, created_at, updated_at FROM quiz_sets WHERE id = ?",
      setId
    );
    List<QuestionDto> questions = loadQuestionsForSet(setId);
    return new QuizSetDto(
      ((Number) row.get("id")).longValue(),
      ((Number) row.get("owner_id")).longValue(),
      (String) row.get("title"),
      row.get("description") == null ? "" : (String) row.get("description"),
      (String) row.get("visibility"),
      (String) row.get("share_code"),
      row.get("copied_from_id") == null ? null : ((Number) row.get("copied_from_id")).longValue(),
      iso(row.get("deleted_at")),
      iso(row.get("created_at")),
      iso(row.get("updated_at")),
      questions
    );
  }

  private List<QuestionDto> loadQuestionsForSet(long setId) {
    var qRows = db.queryForList(
      """
      SELECT id, quiz_set_id, type, content, image_url, time_limit_ms, points, explanation, position
      FROM questions
      WHERE quiz_set_id = ? AND deleted_at IS NULL
      ORDER BY position, id
      """,
      setId
    );
    if (qRows.isEmpty()) return List.of();

    Map<Long, List<ChoiceDto>> choicesByQ = new HashMap<>();
    db.query(
      """
      SELECT c.id, c.question_id, c.content, c.position, c.is_correct
      FROM choices c
      JOIN questions q ON q.id = c.question_id
      WHERE q.quiz_set_id = ? AND q.deleted_at IS NULL
      ORDER BY c.question_id, c.position
      """,
      rs -> {
        long qid = rs.getLong("question_id");
        choicesByQ
          .computeIfAbsent(qid, k -> new ArrayList<>())
          .add(
            new ChoiceDto(
              rs.getLong("id"),
              rs.getString("content"),
              rs.getInt("position"),
              rs.getBoolean("is_correct")
            )
          );
      },
      setId
    );

    List<QuestionDto> out = new ArrayList<>(qRows.size());
    for (var r : qRows) {
      long qid = ((Number) r.get("id")).longValue();
      out.add(
        new QuestionDto(
          qid,
          ((Number) r.get("quiz_set_id")).longValue(),
          (String) r.get("type"),
          (String) r.get("content"),
          (String) r.get("image_url"),
          r.get("time_limit_ms") == null ? null : ((Number) r.get("time_limit_ms")).intValue(),
          ((Number) r.get("points")).intValue(),
          (String) r.get("explanation"),
          ((Number) r.get("position")).intValue(),
          choicesByQ.getOrDefault(qid, List.of())
        )
      );
    }
    return out;
  }

  private QuestionDto loadSingleQuestion(long questionId) {
    var r = db.queryForMap(
      "SELECT id, quiz_set_id, type, content, image_url, time_limit_ms, points, explanation, position FROM questions WHERE id = ?",
      questionId
    );
    List<ChoiceDto> choices = db.query(
      "SELECT id, content, position, is_correct FROM choices WHERE question_id = ? ORDER BY position",
      (rs, n) ->
        new ChoiceDto(
          rs.getLong("id"),
          rs.getString("content"),
          rs.getInt("position"),
          rs.getBoolean("is_correct")
        ),
      questionId
    );
    return new QuestionDto(
      ((Number) r.get("id")).longValue(),
      ((Number) r.get("quiz_set_id")).longValue(),
      (String) r.get("type"),
      (String) r.get("content"),
      (String) r.get("image_url"),
      r.get("time_limit_ms") == null ? null : ((Number) r.get("time_limit_ms")).intValue(),
      ((Number) r.get("points")).intValue(),
      (String) r.get("explanation"),
      ((Number) r.get("position")).intValue(),
      choices
    );
  }
}
