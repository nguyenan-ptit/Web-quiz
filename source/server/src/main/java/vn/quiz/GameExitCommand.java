package vn.quiz;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.function.LongPredicate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static vn.quiz.Problem.require;

@Service
class GameExitCommand {
    record Result(RoomSocket.Reply confirmation, RoomService.Snapshot snapshot, RoomSocket.Reply event) {}

    private final GameService games;
    private final RoomService rooms;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    GameExitCommand(GameService games, RoomService rooms, JdbcTemplate db, ObjectMapper json) {
        this.games = games;
        this.rooms = rooms;
        this.db = db;
        this.json = json;
    }

    @Transactional
    public Result execute(AuthService.Identity actor, String request, String fingerprint, String room,
                          String gameId, Long target, boolean end, LongPredicate online, long version, long now) {
        // Serialize the first write and a concurrent retry, even on different server instances.
        db.queryForObject("SELECT id FROM user_sessions WHERE id=? FOR UPDATE", String.class, actor.sessionId());
        var saved = db.queryForList("SELECT fingerprint, reply_json FROM game_exit_receipts WHERE session_id=? AND request_id=?",
                actor.sessionId(), request);
        try {
            if (!saved.isEmpty()) {
                var receipt = saved.get(0);
                require(fingerprint.equals(receipt.get("fingerprint")), "BAD_REQUEST", "requestId đã được dùng với nội dung khác.");
                return new Result(json.readValue((String) receipt.get("reply_json"), RoomSocket.Reply.class), null, null);
            }
            require(room != null, "ROOM_NOT_FOUND", "Bạn chưa tham gia phòng nào.");
            boolean finished = games.leaveGame(room, gameId, actor.userId(), target, end);
            var snapshot = rooms.snapshot(room, version, online);
            Object payload = finished ? games.finalStandings(gameId) : Map.of("entries", games.leaderboardEntries(gameId));
            String type = finished ? "GAME_FINISHED" : "LEADERBOARD_UPDATED";
            var confirmation = end ? new RoomSocket.Reply(type, request, now, payload)
                    : new RoomSocket.Reply("ROOM_LEFT", request, now, Map.of("roomId", room, "reason", "Bạn đã rời trận."));
            db.update("INSERT INTO game_exit_receipts(session_id,request_id,fingerprint,reply_json) VALUES (?,?,?,?)",
                    actor.sessionId(), request, fingerprint, json.writeValueAsString(confirmation));
            return new Result(confirmation, snapshot, new RoomSocket.Reply(type, null, now, payload));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không xử lý được xác nhận rời trận.", e);
        }
    }
}
