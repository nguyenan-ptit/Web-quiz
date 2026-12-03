package vn.quiz;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static vn.quiz.Fixtures.*;
import org.junit.jupiter.api.*;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@DisplayName("Người 1 và 2 - Đường dẫn API và mã lỗi HTTP")
class ApiTest {
  final AuthService auth = mock(AuthService.class);
  final QuizSetService sets = mock(QuizSetService.class);
  final GameHistoryService history = mock(GameHistoryService.class);
  final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AuthController(auth), new QuizSetController(auth, sets), new GameHistoryController(auth, history))
      .setControllerAdvice(new AuthController.Errors()).build();

  @BeforeEach void setup() { when(auth.fromHeader(any())).thenReturn(user(1)); }

  @Test void maLoiHttp() throws Exception {
    for (var e : java.util.Map.of("UNAUTHENTICATED", 401, "FORBIDDEN", 403, "NOT_FOUND", 404, "BAD_REQUEST", 400).entrySet()) {
      doThrow(new Problem(e.getKey(), "loi")).when(history).getDetail(any(), any());
      mvc.perform(get("/api/games/g")).andExpect(status().is(e.getValue())).andExpect(jsonPath("$.code").value(e.getKey())).andExpect(jsonPath("$.message").value("loi"));
    }
  }
  @Test void thamSoMacDinh() throws Exception {
    mvc.perform(get("/api/quiz-sets")).andExpect(status().isOk());
    verify(sets).list(user(1), "mine");
    mvc.perform(get("/api/games")).andExpect(status().isOk());
    verify(history).list(user(1), "player");
  }
  @Test void ketQuaCuaToi() throws Exception { mvc.perform(get("/api/games/abc/my-result")).andExpect(status().isOk()); verify(history).getMyResult(user(1), "abc"); }
  @Test void xepHangPhaiDangNhap() throws Exception {
    when(auth.fromHeader(any())).thenThrow(new Problem("UNAUTHENTICATED", "x"));
    mvc.perform(get("/api/leaderboard")).andExpect(status().isUnauthorized());
    verifyNoInteractions(history);
  }
  @Test void thaoTacBoDe() throws Exception {
    mvc.perform(put("/api/questions/7").contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"SINGLE\",\"choices\":[{\"content\":\"a\",\"isCorrect\":true}]}")).andExpect(status().isOk());
    verify(sets).updateQuestion(eq(user(1)), eq(7L), argThat(q -> q.choices().get(0).isCorrect()));
    mvc.perform(patch("/api/questions/7/move").contentType(MediaType.APPLICATION_JSON).content("{\"dir\":-1}")).andExpect(status().isOk());
    verify(sets).moveQuestion(user(1), 7, -1);
    mvc.perform(delete("/api/quiz-sets/3")).andExpect(jsonPath("$.deleted").value(true));
    mvc.perform(post("/api/quiz-sets/3/import").contentType(MediaType.APPLICATION_JSON).content("{\"csv\":\"x\"}")).andExpect(status().isOk());
    verify(sets).importCsv(user(1), 3, "x");
  }
  @Test void dangNhapThieuTruong() throws Exception {
    mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"\",\"password\":\"x\"}")).andExpect(status().isBadRequest());
    mvc.perform(post("/api/auth/guest").contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\" \"}")).andExpect(status().isBadRequest());
    verify(auth, never()).login(any(), any());
  }
}
