package vn.quiz;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static vn.quiz.Fixtures.*;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.web.socket.*;

@DisplayName("Người 1 - Giao thức WebSocket")
class RoomSocketTest {

  static class TestClock extends Clock {

    Instant t = NOW;

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId z) {
      return this;
    }

    @Override
    public Instant instant() {
      return t;
    }
  }

  static class Client {

    final WebSocketSession ws = mock(WebSocketSession.class);
    final List<JsonNode> got = new ArrayList<>();
    boolean open = true;
    CloseStatus closed;

    Client(String id) throws Exception {
      when(ws.getId()).thenReturn(id);
      when(ws.isOpen()).thenAnswer(i -> open);
      doAnswer(i -> got.add(JSON.readTree(((TextMessage) i.getArgument(0)).getPayload())))
        .when(ws)
        .sendMessage(any());
      doAnswer(i -> {
        open = false;
        closed = i.getArgument(0);
        return null;
      })
        .when(ws)
        .close(any());
    }

    JsonNode last() {
      return got.get(got.size() - 1);
    }

    long count(String type) {
      return got
        .stream()
        .filter(n -> type.equals(n.path("type").asText()))
        .count();
    }
  }

  final TestClock clock = new TestClock();
  final AuthService auth = mock(AuthService.class);
  final RoomService rooms = mock(RoomService.class);
  final GameService games = mock(GameService.class);
  final FakeDb receipts = new FakeDb();
  final RoomSocket socket = new RoomSocket(
    auth,
    rooms,
    JSON,
    clock,
    games,
    new GameExitCommand(games, rooms, receipts, JSON),
    FakeDb.tx()
  );

  @BeforeEach
  void setup() {
    receipts.answer("FROM user_sessions WHERE id=? FOR UPDATE", args -> args[0]);
    receipts.answer("FROM game_exit_receipts", args ->
      receipts
        .writes("INSERT INTO game_exit_receipts")
        .stream()
        .map(FakeDb.Write::args)
        .filter(row -> row.get(0).equals(args[0]) && row.get(1).equals(args[1]))
        .map(row -> FakeDb.row("fingerprint", row.get(2), "reply_json", row.get(3)))
        .toList()
    );
    socket.lastHistoryCleanup = NOW.toEpochMilli() + 10_000_000;
    when(auth.user(any())).thenCallRealMethod();
    when(rooms.snapshot(anyString(), anyLong(), any())).thenAnswer(i ->
      new RoomService.Snapshot(
        "R",
        "ABC234",
        "P",
        "WAITING",
        "PUBLIC",
        false,
        1,
        20,
        2,
        List.of(
          new RoomService.Member(1, "A", false, true),
          new RoomService.Member(2, "B", false, true)
        ),
        i.getArgument(1),
        null,
        30000,
        true,
        false
      )
    );
  }

  Client connect(String id) throws Exception {
    Client c = new Client(id);
    socket.afterConnectionEstablished(c.ws);
    return c;
  }

  Client login(String id, long user) throws Exception {
    Client c = connect(id);
    doReturn(user(user))
      .when(auth)
      .authenticate("tok" + user);
    send(c, "AUTH", "{'token':'tok" + user + "'}");
    assertEquals(1, c.count("AUTH_OK"));
    return c;
  }

  void send(Client c, String type, String payload) {
    send(c, UUID.randomUUID().toString(), type, payload);
  }

  void send(Client c, String id, String type, String payload) {
    raw(
      c,
      json("{'requestId':'" + id + "','type':'" + type + "','payload':" + payload + "}").toString()
    );
  }

  void raw(Client c, String s) {
    socket.handleTextMessage(c.ws, new TextMessage(s));
  }

  void assertError(Client c, String code) {
    assertEquals("ERROR", c.last().path("type").asText());
    assertEquals(code, c.last().path("payload").path("code").asText());
  }

  @Test
  void phaiAuthTruoc() throws Exception {
    Client c = connect("c");
    send(c, "PING", "{}");
    assertError(c, "UNAUTHENTICATED");
    assertEquals(4001, c.closed.getCode());
  }

  @Test
  void lastOfflineTimeoutPublishesFinalStandingsToHost() throws Exception {
    Client host = login("host", 1);
    var games = socket.games;
    when(games.findExpiredRounds()).thenReturn(
      List.of(new GameService.ExpiredRound("last", "R", 2))
    );
    when(games.timeoutRound("last")).thenReturn(
      new GameService.SubmitResult("last", "TIMEOUT", 0, 10, 0, 0, null, true, true)
    );
    when(games.gameStartedPayload("last")).thenReturn(
      new GameService.GameFinishedPayload("g", List.of())
    );
    socket.sweepExpiredRounds();
    assertEquals(1, host.count("GAME_FINISHED"));
  }

  @Test
  void failedTimeoutDoesNotBlockAnotherRoomAndIsRetriedNextSweep() {
    var first = new GameService.ExpiredRound("first", "A", 1);
    var second = new GameService.ExpiredRound("second", "B", 2);
    when(games.findExpiredRounds()).thenReturn(List.of(first, second)).thenReturn(List.of(first));
    when(games.timeoutRound("first"))
      .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("test"))
      .thenReturn(null);
    socket.sweepExpiredRounds();
    verify(games).timeoutRound("second");
    socket.sweepExpiredRounds();
    verify(games, times(2)).timeoutRound("first");
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = { false, true })
  void onlyPlayerWhoseRoundExpiredReceivesNextQuestion(boolean leaderboardFails) throws Exception {
    Client waiting = login("still-answering", 1);
    Client expired = login("expired", 2);
    var next = new GameService.QuestionView(
      "r2",
      1,
      3,
      "SINGLE",
      "Q2",
      null,
      100,
      30000,
      List.of(),
      clock.millis(),
      clock.millis() + 30000
    );
    when(games.findExpiredRounds()).thenReturn(List.of(new GameService.ExpiredRound("r1", "R", 2)));
    when(games.timeoutRound("r1")).thenReturn(
      new GameService.SubmitResult("r1", "TIMEOUT", 0, 10, 0, 0, next, false, false)
    );
    when(games.gameIdForRound("r1")).thenReturn("g");
    when(games.leaderboardEntries("g")).thenAnswer(call -> {
      assertEquals(1, expired.count("QUESTION_TIMED_OUT"));
      assertEquals("QUESTION_STARTED", expired.last().path("type").asText());
      assertEquals("r2", expired.last().at("/payload/question/roundId").asText());
      if (leaderboardFails) throw new org.springframework.dao.DataAccessResourceFailureException(
        "test"
      );
      return List.of();
    });
    socket.sweepExpiredRounds();
    verify(games).leaderboardEntries("g");
    assertEquals(leaderboardFails ? 0 : 1, waiting.count("LEADERBOARD_UPDATED"));
    assertEquals(0, waiting.count("QUESTION_TIMED_OUT"));
    assertEquals(0, waiting.count("QUESTION_STARTED"));
  }

  @Test
  void reconnectReturnsActiveRoundWithOriginalDeadline() throws Exception {
    when(rooms.current(2)).thenReturn("R");
    when(rooms.snapshot(eq("R"), anyLong(), any())).thenReturn(
      new RoomService.Snapshot(
        "R",
        "ABC234",
        "P",
        "PLAYING",
        "PUBLIC",
        false,
        1,
        20,
        2,
        List.of(),
        1,
        null,
        30000,
        true,
        false
      )
    );
    long deadline = clock.millis() + 12000;
    var question = new GameService.QuestionView(
      "r2",
      1,
      3,
      "SINGLE",
      "Q2",
      null,
      100,
      30000,
      List.of(),
      deadline - 30000,
      deadline
    );
    var game = new GameService.GameStartedPayload(
      "g",
      "SELF_PACED",
      3,
      clock.millis() - 48000,
      "Quiz",
      1,
      false
    );
    when(socket.games.runningGame("R", 2)).thenReturn(
      new GameService.RunningGame(game, List.of(), question)
    );
    var response = login("returning", 2).last();
    assertEquals("GAME_RESUMED", response.path("type").asText());
    assertEquals("r2", response.at("/payload/question/roundId").asText());
    assertEquals(deadline, response.at("/payload/question/deadlineAt").asLong());
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(
    strings = { "{}", "{'hostPlays':false}", "{'hostPlays':true}" }
  )
  void startGamePublishesSelectedHostRole(String payload) throws Exception {
    Client host = login("host", 1);
    when(rooms.current(1)).thenReturn("R");
    boolean plays = json(payload).path("hostPlays").asBoolean(false);
    var started = new GameService.GameStartedPayload(
      "g",
      "SELF_PACED",
      1,
      clock.millis(),
      "Quiz",
      1,
      plays
    );
    when(games.startGame("R", 1, plays)).thenReturn(
      new GameService.StartGameResult(started, Map.of())
    );
    send(host, "START_GAME", payload);
    var event = host.got
      .stream()
      .filter(n -> "GAME_STARTED".equals(n.path("type").asText()))
      .findFirst()
      .orElseThrow();
    assertEquals(plays, event.get("payload").get("hostPlays").booleanValue());
  }

  @Test
  void quaHanAuthBiDong() throws Exception {
    Client c = connect("c");
    clock.t = NOW.plusSeconds(6);
    socket.sweep();
    assertEquals(4001, c.closed.getCode());
  }

  @Test
  void pingPong() throws Exception {
    Client c = login("c", 1);
    String id = UUID.randomUUID().toString();
    send(c, id, "PING", "{}");
    assertEquals("PONG", c.last().path("type").asText());
    assertEquals(id, c.last().path("requestId").asText());
    assertEquals(NOW.toEpochMilli(), c.last().path("serverTime").asLong());
  }

  @Test
  void endGameAcknowledgesWithStandingsAndCanReplay() throws Exception {
    when(rooms.current(anyLong())).thenReturn("R");
    Client host = login("host", 1);
    Client player = login("player", 2);
    when(socket.games.leaveGame(eq("R"), eq("g"), eq(1L), isNull(), eq(true))).thenReturn(true);
    var entry = new GameService.LeaderboardEntry(2L, "B", 40, 1, 1, "COMPLETED", 1);
    when(socket.games.finalStandings("g")).thenReturn(
      new GameService.GameFinishedPayload("g", List.of(entry))
    );
    String request = UUID.randomUUID().toString();
    send(host, request, "END_GAME", "{'gameId':'g'}");
    assertEquals("GAME_FINISHED", host.last().path("type").asText());
    assertEquals(request, host.last().path("requestId").asText());
    assertEquals(40, host.last().at("/payload/standings/0/totalScore").asInt());
    var original = host.last();
    socket.histories.get(user(1).sessionId()).entries.clear();
    send(host, request, "END_GAME", "{'gameId':'g'}");
    assertEquals(original, host.last());
    assertEquals(1, player.count("GAME_FINISHED"));
    assertEquals(2, host.count("GAME_FINISHED"));
    assertEquals(0, host.count("ROOM_LEFT"));
    verify(socket.games).leaveGame(eq("R"), eq("g"), eq(1L), isNull(), eq(true));
  }

  @Test
  void lostLeaveResponseCanReplayAfterReconnectWithoutRoom() throws Exception {
    when(rooms.current(2)).thenReturn("R");
    Client first = login("first", 2);
    String request = UUID.randomUUID().toString();
    doThrow(new java.io.IOException("lost reply"))
      .when(first.ws)
      .sendMessage(
        argThat(
          message ->
            message instanceof TextMessage frame && frame.getPayload().contains("ROOM_LEFT")
        )
      );
    send(first, request, "LEAVE_GAME", "{'gameId':'g'}");
    assertEquals(0, first.count("ROOM_LEFT"));
    assertEquals(1, receipts.writes("INSERT INTO game_exit_receipts").size());
    socket.histories.clear();
    when(rooms.current(2)).thenReturn(null);
    Client returned = login("second", 2);
    send(returned, request, "END_GAME", "{'gameId':'g'}");
    assertError(returned, "BAD_REQUEST");
    send(returned, request, "LEAVE_GAME", "{'gameId':'g'}");
    assertEquals("ROOM_LEFT", returned.last().path("type").asText());
    assertEquals("R", returned.last().at("/payload/roomId").asText());
    assertEquals(request, returned.last().path("requestId").asText());
    verify(games).leaveGame(eq("R"), eq("g"), eq(2L), isNull(), eq(false));
  }

  @Test
  void failedStandingsReadDoesNotPublishOrSaveSuccess() throws Exception {
    when(rooms.current(anyLong())).thenReturn("R");
    Client host = login("host", 1);
    Client player = login("player", 2);
    when(games.leaveGame(eq("R"), eq("g"), eq(1L), isNull(), eq(true))).thenReturn(true);
    when(games.finalStandings("g")).thenThrow(
      new org.springframework.dao.DataAccessResourceFailureException("read failed")
    );
    send(host, "END_GAME", "{'gameId':'g'}");
    assertError(host, "BAD_REQUEST");
    assertTrue(receipts.writes("INSERT INTO game_exit_receipts").isEmpty());
    assertEquals(0, player.count("GAME_FINISHED"));
  }

  @Test
  void authReportsWhetherRoomStateWillFollow() throws Exception {
    Client lobby = login("lobby", 1);
    var noRoom = lobby.last().path("payload");
    assertEquals(1, noRoom.path("userId").asLong());
    assertTrue(noRoom.has("hasRoom"));
    assertFalse(noRoom.get("hasRoom").asBoolean());

    when(rooms.current(2)).thenReturn("R");
    Client waiting = login("waiting", 2);
    assertTrue(waiting.got.get(0).at("/payload/hasRoom").asBoolean());
    assertEquals("WAITING", waiting.got.get(1).at("/payload/status").asText());
  }

  @Test
  void sanhCapNhatChoNguoiDangTheoDoi() throws Exception {
    var a = login("a", 1);
    var b = login("b", 2);
    var room = new RoomService.LobbyRoom(
      "R",
      "ABC234",
      "Phòng A",
      "A",
      null,
      "SELF_PACED",
      1,
      20,
      true,
      "WAITING"
    );
    when(rooms.lobbyRooms()).thenReturn(List.of(room));

    String request = UUID.randomUUID().toString();
    send(a, request, "LOBBY_SUBSCRIBE", "{}");
    assertEquals(request, a.last().path("requestId").asText());
    assertEquals("ABC234", a.last().at("/payload/rooms/0/roomCode").asText());

    socket.refreshLobby();
    assertEquals(1, a.count("LOBBY_ROOMS"));

    when(rooms.lobbyRooms()).thenReturn(List.of());
    socket.refreshLobby();
    assertEquals(2, a.count("LOBBY_ROOMS"));
    assertEquals(0, a.last().at("/payload/rooms").size());
    assertEquals(0, b.count("LOBBY_ROOMS"));

    send(a, "LOBBY_UNSUBSCRIBE", "{}");
    clearInvocations(rooms);
    socket.refreshLobby();
    verify(rooms, never()).lobbyRooms();
  }

  @Test
  void thongDiepHong() throws Exception {
    Client c = login("c", 1);
    for (String s : List.of(
      "khong phai json",
      "[]",
      "{}",
      "{\"requestId\":\"x\",\"type\":\"PING\",\"payload\":{}}"
    )) {
      raw(c, s);
      assertError(c, "BAD_REQUEST");
    }
    assertTrue(c.open);
  }

  @Test
  void thongDiepQuaLon() throws Exception {
    Client c = login("c", 1);
    raw(c, "x".repeat(16385));
    assertError(c, "BAD_REQUEST");
  }

  @Test
  void loaiThongDiepLa() throws Exception {
    when(rooms.current(1)).thenReturn("R");
    Client c = login("c", 1);
    send(c, "HACK", "{}");
    assertError(c, "BAD_REQUEST");
  }

  @Test
  void guiTrungChiXuLyMotLan() throws Exception {
    when(rooms.create(any(), any())).thenReturn("R");
    Client c = login("c", 1);
    String id = UUID.randomUUID().toString();
    send(c, id, "CREATE_ROOM", "{'title':'P','maxPlayers':5}");
    send(c, id, "CREATE_ROOM", "{'maxPlayers':5,'title':'P'}");
    verify(rooms, times(1)).create(any(), any());
    assertEquals(2, c.count("ROOM_STATE"));
  }

  @Test
  void cungRequestIdKhacNoiDungBiTuChoi() throws Exception {
    when(rooms.create(any(), any())).thenReturn("R");
    Client c = login("c", 1);
    String id = UUID.randomUUID().toString();
    send(c, id, "CREATE_ROOM", "{'title':'A'}");
    send(c, id, "CREATE_ROOM", "{'title':'B'}");
    assertError(c, "BAD_REQUEST");
    verify(rooms, times(1)).create(any(), any());
  }

  @Test
  void vaoPhongThiCaPhongDuocBao() throws Exception {
    when(rooms.byCode("ABC234")).thenReturn("R");
    Client a = login("a", 1),
      b = login("b", 2),
      out = login("x", 9);
    send(b, "JOIN_ROOM", "{'roomCode':'ABC234','displayName':'B'}");
    assertEquals(1, a.count("ROOM_UPDATED"));
    assertEquals(1, b.count("ROOM_STATE"));
    assertEquals(0, out.count("ROOM_UPDATED"));
  }

  @Test
  void loiNghiepVuTraVeClient() throws Exception {
    when(rooms.byCode(any())).thenReturn("R");
    when(rooms.join(any(), any(), any())).thenThrow(new Problem("ROOM_FULL", "Đầy"));
    Client c = login("c", 1);
    send(c, "JOIN_ROOM", "{'roomCode':'ABC234'}");
    assertError(c, "ROOM_FULL");
    assertTrue(c.open);
  }

  @Test
  void nguoiBiMoiRaNhanThongBao() throws Exception {
    when(rooms.current(anyLong())).thenReturn("R");
    Client a = login("a", 1),
      b = login("b", 2);
    when(rooms.manage(eq(1L), eq("R"), eq("KICK_MEMBER"), eq(2L), any())).thenReturn(
      new RoomService.Change("R", List.of(1L, 2L), 2L, false)
    );
    send(a, "KICK_MEMBER", "{'targetUserId':2}");
    assertEquals(1, b.count("MEMBER_KICKED"));
  }

  @Test
  void dongPhongThiBaoNguoiConLai() throws Exception {
    when(rooms.current(anyLong())).thenReturn("R");
    Client a = login("a", 1),
      b = login("b", 2);
    when(rooms.leave(eq(1L), eq("R"), any())).thenReturn(
      new RoomService.Change("R", List.of(1L, 2L), null, true)
    );
    send(a, "LEAVE_ROOM", "{}");
    assertEquals(1, b.count("ROOM_CLOSED"));
    assertEquals(0, a.count("ROOM_CLOSED"));
    assertEquals(1, a.count("ROOM_LEFT"));
  }

  @Test
  void ketNoiMoiThayKetNoiCuBR21() throws Exception {
    Client old = login("a", 1),
      fresh = login("b", 1);
    assertEquals(1, old.count("SESSION_REPLACED"));
    assertEquals(4002, old.closed.getCode());
    socket.afterConnectionClosed(old.ws, CloseStatus.NORMAL);
    assertTrue(socket.online(1));
    assertTrue(fresh.open);
  }

  @Test
  void imLang30GiayBiDongBR20() throws Exception {
    Client c = login("c", 1);
    clock.t = NOW.plusSeconds(30);
    socket.sweep();
    assertTrue(c.open);
    clock.t = NOW.plusMillis(30_001);
    socket.sweep();
    assertEquals(4000, c.closed.getCode());
  }

  @Test
  void matMangDuocGiuCho30Giay() throws Exception {
    when(rooms.current(1)).thenReturn("R");
    when(rooms.leave(anyLong(), any(), any())).thenReturn(
      new RoomService.Change("R", List.of(), null, false)
    );
    Client c = login("c", 1);
    c.open = false;
    socket.afterConnectionClosed(c.ws, CloseStatus.NORMAL);
    clock.t = NOW.plusMillis(29_999);
    socket.sweep();
    verify(rooms, never()).leave(anyLong(), any(), any());
    clock.t = NOW.plusSeconds(30);
    socket.sweep();
    verify(rooms, times(1)).leave(eq(1L), eq("R"), any());
  }

  @Test
  void quayLaiKipThiKhongBiRoi() throws Exception {
    when(rooms.current(1)).thenReturn("R");
    Client c = login("c", 1);
    c.open = false;
    socket.afterConnectionClosed(c.ws, CloseStatus.NORMAL);
    clock.t = NOW.plusSeconds(20);
    Client again = login("d", 1);
    clock.t = NOW.plusSeconds(40);
    socket.sweep();
    verify(rooms, never()).leave(anyLong(), any(), any());
    assertEquals(1, again.count("ROOM_STATE"));
  }

  @Nested
  @DisplayName("Người 3 - Gửi đáp án")
  class GuiDapAn {

    Client c;

    @BeforeEach
    void in() throws Exception {
      when(rooms.current(1)).thenReturn("R");
      c = login("c", 1);
    }

    @Test
    void duLieuSaiBiTuChoi() {
      for (String p : List.of(
        "{}",
        "{'roundId':'r'}",
        "{'roundId':'r','choiceIds':[]}",
        "{'roundId':'r','choiceIds':['1']}",
        "{'roundId':'r','choiceIds':[0]}"
      )) {
        send(c, "SUBMIT_ANSWER", p);
        assertError(c, "BAD_REQUEST");
        assertFalse(
          c.last().path("payload").path("message").asText().contains("không được hỗ trợ"),
          p
        );
      }
    }

    @Disabled("Người 3 chưa làm: RoomSocket chưa gọi GameService.submitAnswer")
    @Test
    void dapAnHopLeDuocXuLy() {
      send(c, "SUBMIT_ANSWER", "{'roundId':'r','choiceIds':[1]}");
      assertEquals("ANSWER_RECORDED", c.last().path("type").asText());
    }
  }

  @Nested
  class Chat {

    final RoomService.ChatMessage hello = new RoomService.ChatMessage(
      125,
      "R",
      1,
      "A",
      "Xin chào",
      NOW.toString()
    );
    Client a, b, out;

    @BeforeEach
    void phong() throws Exception {
      when(rooms.current(1)).thenReturn("R");
      when(rooms.current(2)).thenReturn("R");
      a = login("a", 1);
      b = login("b", 2);
      out = login("x", 9);
      when(rooms.sendChat(eq(1L), eq("R"), any())).thenReturn(
        new RoomService.ChatSent(hello, List.of(1L, 2L))
      );
    }

    void chat(Client c, String content) {
      send(c, "SEND_CHAT", "{'content':'" + content + "'}");
    }

    @Test
    void caPhongNhanDungMotTinT1T2() {
      String id = UUID.randomUUID().toString();
      send(a, id, "SEND_CHAT", "{'content':'  Xin chào '}");
      verify(rooms).sendChat(1, "R", "Xin chào");
      assertEquals("CHAT_MESSAGE", a.last().path("type").asText());
      assertEquals(id, a.last().path("requestId").asText());
      assertEquals(1, a.count("CHAT_MESSAGE"));
      assertEquals(1, b.count("CHAT_MESSAGE"));
      assertTrue(b.last().path("requestId").isNull());
      assertEquals("R", b.last().path("payload").path("roomId").asText());
      assertEquals("Xin chào", b.last().path("payload").path("message").path("content").asText());
      assertEquals(0, out.count("CHAT_MESSAGE"));
    }

    @Test
    void nguoiKhongOPhongNao() {
      chat(out, "x");
      assertError(out, "ROOM_NOT_FOUND");
    }

    @Test
    void tinSaiKhongToiServiceT4() {
      chat(a, "   ");
      assertError(a, "BAD_REQUEST");
      chat(a, "a".repeat(301));
      assertError(a, "BAD_REQUEST");
      verify(rooms, never()).sendChat(anyLong(), any(), any());
    }

    @Test
    void ba_tramEmojiGuiDuocT5() {
      chat(a, "😀".repeat(300));
      assertEquals("CHAT_MESSAGE", a.last().path("type").asText());
    }

    @Test
    void quaNhanhBiChanRoiMoLaiT6T7() {
      for (int i = 0; i < 5; i++) {
        chat(a, "m" + i);
        clock.t = clock.t.plusSeconds(1);
      }
      chat(a, "m5");
      assertError(a, "RATE_LIMITED");
      verify(rooms, times(5)).sendChat(eq(1L), eq("R"), any());
      clock.t = NOW.plusSeconds(10); // đủ 10 giây kể từ tin đầu
      chat(a, "m6");
      assertEquals("CHAT_MESSAGE", a.last().path("type").asText());
    }

    @Test
    void taiLaiTrangVanBiChanT8() throws Exception {
      for (int i = 0; i < 5; i++) chat(a, "m" + i);
      Client again = login("a2", 1);
      chat(again, "m5");
      assertError(again, "RATE_LIMITED");
    }

    @Test
    void guiLaiCungRequestIdKhongTinhThemT9() {
      String id = UUID.randomUUID().toString();
      send(a, id, "SEND_CHAT", "{'content':'x'}");
      send(a, id, "SEND_CHAT", "{'content':'x'}");
      verify(rooms, times(1)).sendChat(anyLong(), any(), any());
      assertEquals(1, b.count("CHAT_MESSAGE"));
      for (int i = 0; i < 4; i++) chat(a, "m" + i);
      assertEquals("CHAT_MESSAGE", a.last().path("type").asText());
      chat(a, "thua");
      assertError(a, "RATE_LIMITED");
    }

    @Test
    void loiNghiepVuKhongAiNhanT3T12() {
      when(rooms.sendChat(eq(1L), eq("R"), any())).thenThrow(
        new Problem("ROOM_NOT_WAITING", "Đang chơi")
      );
      chat(a, "x");
      assertError(a, "ROOM_NOT_WAITING");
      assertEquals(0, b.count("CHAT_MESSAGE"));
    }

    @Test
    void luuLoiKhongAiNhanVaKhongTinhGioiHanT14() {
      when(rooms.sendChat(eq(1L), eq("R"), any())).thenThrow(
        new org.springframework.dao.DataAccessResourceFailureException("db")
      );
      for (int i = 0; i < 6; i++) {
        chat(a, "x" + i);
        assertEquals("ERROR", a.last().path("type").asText());
      }
      assertEquals(0, b.count("CHAT_MESSAGE"));
      reset(rooms);
      when(rooms.current(1)).thenReturn("R");
      when(rooms.sendChat(eq(1L), eq("R"), any())).thenReturn(
        new RoomService.ChatSent(hello, List.of(1L, 2L))
      );
      chat(a, "lan nay duoc");
      assertEquals("CHAT_MESSAGE", a.last().path("type").asText());
    }

    @Test
    void lichSuKhiVaoPhongVaKetNoiLaiT10T11() throws Exception {
      when(rooms.byCode("ABC234")).thenReturn("R");
      when(rooms.recentChat("R")).thenReturn(List.of(hello));
      when(rooms.current(9)).thenReturn(null);
      send(out, "JOIN_ROOM", "{'roomCode':'ABC234','displayName':'X'}");
      assertEquals("CHAT_HISTORY", out.last().path("type").asText());
      assertEquals("R", out.last().path("payload").path("roomId").asText());
      assertEquals(125, out.last().path("payload").path("messages").get(0).path("id").asLong());
      Client again = login("b2", 2); // b kết nối lại khi đang ở phòng R
      assertEquals(1, again.count("ROOM_STATE"));
      assertEquals(1, again.count("CHAT_HISTORY"));
    }

    @Test
    void donBoDemCu() {
      chat(a, "x");
      assertEquals(1, socket.chatTimes.size());
      clock.t = NOW.plusSeconds(10);
      socket.sweep();
      assertTrue(socket.chatTimes.isEmpty());
    }
  }
}
