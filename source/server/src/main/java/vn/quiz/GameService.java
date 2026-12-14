package vn.quiz;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static vn.quiz.Problem.require;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class GameService {
    final JdbcTemplate db;
    final RoomService rooms;
    public GameService(JdbcTemplate db, RoomService rooms) {
        this.db = db;
        this.rooms = rooms;
    }
    @Transactional
    public SubmitResult submitAnswer(String roundId, long userId, List<Long> choiceIds, long receivedAt){
        var rounds = db.queryForList("select game_player_id, game_question_id, status, TIMESTAMPDIFF\n" +
                "(MICROSECOND, '1970-01-01 00:00:00', deadline_at) DIV 1000 AS deadline_ms from player_rounds where id = ?", roundId);
        require(!rounds.isEmpty(), "ROUND_NOT_ACTIVE", "Không tìm thấy lượt trả lời. ");
        Map<String, Object> round = rounds.get(0);
        long gamePlayerId = ((Number)round.get("game_player_id")).longValue();

        long ownerUserId = db.queryForObject("select user_id from game_players where id = ?", Long.class, gamePlayerId);
        require(ownerUserId == userId, "FORBIDDEN", "Lượt trả lời này không thuộc về bạn. ");
        require("ACTIVE".equals(round.get("status")), "ROUND_NOT_ACTIVE", "Lượt trả lời đã được chốt. ");
        int currentStreak = ((Number) db.queryForObject("select current_streak from game_players where id = ?", Integer.class, gamePlayerId)).intValue();
        long deadlineMs = ((Number)round.get("deadline_ms")).longValue();
        long gameQuestionId = ((Number)round.get("game_question_id")).longValue();
        String gameId = db.queryForObject("select game_id from game_players where id = ?", String.class, gamePlayerId);
        if(receivedAt >= deadlineMs){
            LocalDateTime closedAt = LocalDateTime.now(ZoneOffset.UTC);
            int update = db.update("update player_rounds set status = 'TIMEOUT', closed_at = ? where id = ? AND status = 'ACTIVE'", closedAt, roundId);
            require(update == 1, "ROUND_NOT_ACTIVE", "Lượt trả lời đã được chốt.");
            QuestionView nextQuestion = openNextRound(gameId, gamePlayerId, gameQuestionId);
            int currentTotalScore = ((Number)db.queryForObject("select total_score from game_players where id = ?", Integer.class, gamePlayerId)).intValue();
            db.update("update game_players set current_streak = 0 where id =  ?", gamePlayerId);
            boolean playerFinished = nextQuestion == null && completePlayer(gameId, gamePlayerId);
            boolean gameFinished = playerFinished && finishGameIfReady(gameId);
            return new SubmitResult(roundId, "TIMEOUT", 0, currentTotalScore, 0, 0, nextQuestion, playerFinished, gameFinished);
        }

        List<Map<String, Object>> gameChoices = db.queryForList("select id, case when is_correct then 1 else 0 end as is_correct from game_choices where game_question_id = ?", gameQuestionId);
        HashSet<Long> validChoice = new HashSet<>();
        HashSet<Long> correctChoiceIds = new HashSet<>();
        HashSet<Long> selectChoiceIds = new HashSet<>(choiceIds);
        for(Map<String, Object> choices : gameChoices){
            long choiceId = ((Number) choices.get("id")).longValue();
            validChoice.add(choiceId);
            int correctId = ((Number) choices.get("is_correct")).intValue();
            if(correctId == 1){
                correctChoiceIds.add(choiceId);
            }
        }
        require(validChoice.containsAll(choiceIds), "INVALID_CHOICE", "Có lựa chọn không thuộc câu hỏi này.");
        boolean isCorrect = selectChoiceIds.equals(correctChoiceIds);
        String result = null;
        int maxPoints = 0;
        int score = 0;

        int streak = 0;
        int correctIncrement = 0;
        if(isCorrect) {
            result = "CORRECT";
            maxPoints = ( db.queryForObject("select points from game_questions where id  = ?", Integer.class, gameQuestionId)).intValue();
            long remainingMs = deadlineMs - receivedAt;
            long durationMs = ((Number) db.queryForObject("select time_limit_ms from game_questions where id = ?", Integer.class, gameQuestionId)).intValue();
            long calculatedScore = maxPoints * remainingMs / durationMs;
            score = (int) Math.max(1, calculatedScore);
            streak = currentStreak + 1;
            correctIncrement = 1;

        }
        else {
            result = "WRONG";
            streak = 0;
        }

        boolean streakBouns = db.queryForObject("select streak_bonus from games where id = ?", Boolean.class, gameId);

        int bonus = 0;
        if(streakBouns && streak >= 2){
            bonus = 10 * (streak - 1);
            bonus = (int) Math.min(50, bonus);
        }
        int update = db.update("update player_rounds set status = ?, score = ?, answered_at = ?, closed_at = ?, bonus = ? where id = ? and status = 'ACTIVE' ", result, score, LocalDateTime.ofInstant(Instant.ofEpochMilli(receivedAt), ZoneOffset.UTC),LocalDateTime.now(ZoneOffset.UTC), bonus,roundId );
        require(update == 1, "ROUND_NOT_ACTIVE", "Lượt trả lời đã được chốt. ");
        for(long choiceId : selectChoiceIds){
            db.update("insert into round_choices (round_id, game_question_id, game_choice_id) values (? , ? , ?)", roundId, gameQuestionId, choiceId);

        }
        db.update("update game_players set total_score = total_score + ?, correct_count = correct_count + ?, current_streak = ?, best_streak = greatest(best_streak, ?) where id = ? ", score + bonus, correctIncrement, streak, streak, gamePlayerId);

        int totalScore = ((Number) db.queryForObject("select total_score from game_players where id = ?", Integer.class, gamePlayerId)).intValue();
        QuestionView nextQuestion = openNextRound(gameId, gamePlayerId, gameQuestionId);
        boolean playerFinished = nextQuestion == null && completePlayer(gameId, gamePlayerId);
        boolean gameFinished = playerFinished && finishGameIfReady(gameId);
        return new SubmitResult(roundId, result, score, totalScore, bonus, streak, nextQuestion, playerFinished, gameFinished);
    }
    public record SubmitResult(String roundId, String result, int score, int totalScore, int bonus, int streak, QuestionView nextQuestion, boolean playerFinished, boolean gameFinished){

    }
    public record ExpiredRound(String roundId, String roomId, long userId){

    }
    public List<ExpiredRound> findExpiredRounds(){
        return db.query("""
                select pr.id round_id, g.room_id, gp.user_id
                from player_rounds pr
                join games g on g.id = pr.game_id
                join game_players gp on gp.id = pr.game_player_id
                where pr.status = 'ACTIVE'
                and pr.deadline_at <= UTC_TIMESTAMP(3)
                and g.status = 'RUNNING'
                order by pr.deadline_at, pr.id
                """, (rs, rowNow) -> new ExpiredRound(
                        rs.getString("round_id"),
                        rs.getString("room_id"),
                        rs.getLong("user_id")
                ));
    };
    @Transactional
    public SubmitResult timeoutRound(String roundId){
        int updatedRounds = db.update("""
                update player_rounds pr join games g on g.id = pr.game_id
                set pr.status = 'TIMEOUT', pr.closed_at = UTC_TIMESTAMP(3)
                where pr.id = ? and pr.status = 'ACTIVE'
                  and pr.deadline_at <= UTC_TIMESTAMP(3) and g.status = 'RUNNING'
                """, roundId);
        if(updatedRounds == 0){
            return null;
        }
        Map<String, Object> round = db.queryForMap("select game_id, game_player_id, game_question_id from player_rounds where id  = ?", roundId);
        String gameId = (String)round.get("game_id");
        long gamePlayerId = ((Number)round.get("game_player_id")).longValue();
        long gameQuestionId = ((Number)round.get("game_question_id")).longValue();
        db.update("update game_players set current_streak = 0 where id = ?", gamePlayerId);
        int totalScore = ((Number)db.queryForObject("select total_score from game_players where id = ?", Integer.class, gamePlayerId)).intValue();
        QuestionView nextQuestion = openNextRound(gameId, gamePlayerId, gameQuestionId);
        boolean playerFinished = nextQuestion == null && completePlayer(gameId, gamePlayerId);
        boolean gameFinished = playerFinished && finishGameIfReady(gameId);
        return new SubmitResult(roundId, "TIMEOUT", 0, totalScore, 0, 0, nextQuestion, playerFinished, gameFinished);
    }
    public record PlayerFinishedPayload(int totalScore, int correctCount, int questionCount){

    }
    public PlayerFinishedPayload playerFinishedPayload(String roundId){
        return db.queryForObject("""
                                select gp.total_score, gp.correct_count, g.question_count
                                from player_rounds pr
                                join game_players gp on gp.id = pr.game_player_id
                                join games g on g.id = pr.game_id
                                where pr.id = ?
                                """, (rs,rowNow) -> new PlayerFinishedPayload(
                                                            rs.getInt("total_score"),
                                                            rs.getInt("correct_count"),
                                                            rs.getInt("question_count")
                                                            ), roundId);
    }
    public record LeaderboardEntry(long userId, String displayName, int totalScore, int answeredCount, int correctCount, String status, int rank){

    }
    public List<LeaderboardEntry> leaderboardEntries(String gameId){
        return db.query("""
                        select gp.user_id,
                              gp.display_name_snapshot,
                              gp.total_score,
                              (select count(*)
                              from player_rounds pr
                              where pr.game_player_id = gp.id
                                and pr.status in ('CORRECT', 'WRONG', 'TIMEOUT')) AS answered_count,
                             gp.correct_count,
                             gp.status,
                             rank() over (order by gp.total_score desc) rank_no
                     from game_players gp
                     where gp.game_id = ?
                     order by rank_no, gp.id
                        """, (rs, rowNum) -> new LeaderboardEntry(
                                            rs.getLong("user_id"),
                                            rs.getString("display_name_snapshot"),
                                            rs.getInt("total_score"),
                                            rs.getInt("answered_count"),
                                            rs.getInt("correct_count"),
                                            rs.getString("status"),
                                            rs.getInt("rank_no")
                                ),
                                gameId
        );

    }
    public String gameIdForRound(String roundId){
        return db.queryForObject(
                "select game_id from player_rounds where id = ?",
                String.class,
                roundId
        );
    }
    public record GameFinishedPayload(String gameId, List<LeaderboardEntry> standings){

    }
    public record GameStartedPayload(String gameId, String mode, long questionCount, long startsAt, String quizTitle, long hostUserId, boolean hostPlays){

    }
    public record QuestionView(String roundId, int index, long total, String type, String content, String imageUrl, int points, int timeLimitMs, List<Map<String, Object>> choices, long startedAt, long deadlineAt){

    }
    public record StartGameResult(GameStartedPayload gameStarted,Map<Long, QuestionView> firstQuestions){

    }
    public record RunningGame(GameStartedPayload game, List<LeaderboardEntry> entries, QuestionView question) {}

    @Transactional(readOnly = true)
    public RunningGame runningGame(String roomId, long userId) {
        var game = db.queryForObject("""
                select id, mode, question_count, quiz_title_snapshot, started_by,
                       exists(select 1 from game_players gp where gp.game_id = games.id and gp.user_id = games.started_by) host_plays,
                       timestampdiff(microsecond, '1970-01-01', started_at) div 1000 starts_ms
                from games where room_id = ? and status = 'RUNNING'
                """, (rs, n) -> new GameStartedPayload(rs.getString("id"), rs.getString("mode"),
                rs.getInt("question_count"), rs.getLong("starts_ms"), rs.getString("quiz_title_snapshot"),
                rs.getLong("started_by"), rs.getBoolean("host_plays")), roomId);
        var active = db.queryForList("""
                select q.*, pr.id round_id,
                       (select count(*) from player_rounds r where r.game_player_id = gp.id) - 1 round_index,
                       timestampdiff(microsecond, '1970-01-01', pr.started_at) div 1000 starts_ms,
                       timestampdiff(microsecond, '1970-01-01', pr.deadline_at) div 1000 deadline_ms
                from game_players gp join player_rounds pr on pr.game_player_id = gp.id
                join game_questions q on q.id = pr.game_question_id
                where gp.game_id = ? and gp.user_id = ? and pr.status = 'ACTIVE'
                """, game.gameId(), userId);
        QuestionView question = null;
        if (!active.isEmpty()) {
            var row = active.get(0);
            question = questionView(row, (String) row.get("round_id"), ((Number) row.get("round_index")).intValue(),
                    game.questionCount(), ((Number) row.get("starts_ms")).longValue(), ((Number) row.get("deadline_ms")).longValue());
        }
        return new RunningGame(game, leaderboardEntries(game.gameId()), question);
    }
    @Transactional
    public GameFinishedPayload gameStartedPayload(String roundId){
        return finalStandings(gameIdForRound(roundId));
    }
    public GameFinishedPayload finalStandings(String gameId) {
        List<LeaderboardEntry> standings = db.query("""
                                                    select gp.user_id,
                                                    gp.display_name_snapshot,
                                                    gp.total_score,
                                                    (select count(*)
                                                    from player_rounds pr
                                                    where pr.game_player_id = gp.id
                                                    and pr.status in ('CORRECT', 'WRONG', 'TIMEOUT')) answered_count,
                                                    gp.correct_count,
                                                    gp.status,
                                                    gp.final_rank
                                                    from game_players gp
                                                    where gp.game_id = ?
                                                    order by gp.final_rank, gp.id
                                                    """, (rs, rowNum) -> new LeaderboardEntry(
                                                                        rs.getLong("user_id"),
                                                                        rs.getString("display_name_snapshot"),
                                                                        rs.getInt("total_score"),
                                                                        rs.getInt("answered_count"),
                                                                        rs.getInt("correct_count"),
                                                                        rs.getString("status"),
                                                                        rs.getInt("final_rank")
                                                            ), gameId);
        return new GameFinishedPayload(gameId, standings);
    }
    @Transactional
    public StartGameResult startGame(String roomId, long userId, boolean hostPlays){
        var room = rooms.lockRoom(roomId);
        long hostId = ((Number) room.get("host_user_id")).longValue();
        require(hostId == userId, "FORBIDDEN", "Chỉ chủ phòng được bắt đầu trận.");
        Number rawQuizSetId = (Number) room.get("quiz_set_id");
        require(rawQuizSetId != null, "INVALID_QUIZ_SET", "Hãy chọn bộ đề trước khi bắt đầu trận.");
        long quizSetId = rawQuizSetId.longValue();
        String quizTitle = rooms.requireUsableQuizSet(quizSetId, userId);
        long questionCount = ((Number) db.queryForObject("select count(*) from questions where quiz_set_id = ? and deleted_at is null", Long.class, quizSetId)).longValue();
        require(questionCount > 0, "INVALID_QUIZ_SET","Bộ đề cần có ít nhất một câu hỏi." );
        String gameId = UUID.randomUUID().toString();
        LocalDateTime startedAt = LocalDateTime.now(ZoneOffset.UTC);
        db.update("INSERT INTO games (id, room_id, quiz_set_id, quiz_title_snapshot, mode, question_time_ms, shuffle_questions, shuffle_choices, streak_bonus, question_count, started_by, started_at)" +
                "SELECT ?,\n" +
                "       r.id,\n" +
                "       r.quiz_set_id,\n" +
                "       ?,\n" +
                "       r.mode,\n" +
                "       r.question_time_ms,\n" +
                "       r.shuffle_questions,\n" +
                "       r.shuffle_choices,\n" +
                "       r.streak_bonus,\n" +
                "       ?,\n" +
                "       ?,\n" +
                "       ?" +
                "FROM rooms r\n" +
                "WHERE r.id = ?", gameId, quizTitle, questionCount, userId, startedAt, roomId);
        db.update("insert into game_questions(game_id, source_question_id, type, content_snapshot, image_url, time_limit_ms, points, explanation, position)" +
                "select g.id," +
                " q.id," +
                " q.type," +
                " q.content," +
                " q.image_url," +
                " coalesce(q.time_limit_ms, g.question_time_ms)," +
                " q.points," +
                " q.explanation," +
                " row_number() over (order by q.position, q.id) " +
                "from questions q join games g on g.id = ? where q.quiz_set_id = g.quiz_set_id and q.deleted_At is null", gameId);
        db.update("insert into game_choices(game_question_id, content_snapshot, position, is_correct)" +
                "select gq.id," +
                "c.content," +
                "c.position," +
                "c.is_correct " +
                "from game_questions gq join choices c on c.question_id = gq.source_question_id where gq.game_id = ?", gameId);
        int insertedPlayers = db.update("insert into game_players(game_id, user_id, display_name_snapshot, shuffle_seed,joined_at)" +
                "select ?," +
                "m.user_id, " +
                "m.display_name," +
                "floor(rand() * 9007199254740991)," +
                "m.joined_at " +
                "from room_members m where m.room_id = ? and m.status = 'JOINED' and (? or m.user_id <> ?)", gameId, roomId, hostPlays, hostId);
        require(insertedPlayers > 0, "BAD_REQUEST", "Cần ít nhất một người chơi ngoài chủ phòng.");
        var players =  db.queryForList("select id, user_id, shuffle_seed from game_players where game_id = ?", gameId);
        var gameQuestions = db.queryForList("select id, time_limit_ms, type, content_snapshot, image_url, points from game_questions where game_id = ? order by position",gameId );
        require(gameQuestions.size() == questionCount, "INVALID_QUIZ_SET", "Số câu hỏi đã chụp không khớp với bộ đề. Vui lòng thử bắt đầu lại.");
        boolean shuffleQuestions = db.queryForObject("select shuffle_questions from games where id = ? ", Boolean.class, gameId);
        Map<Long, QuestionView> firstQuestions = new LinkedHashMap<>();
        for(var player : players){
            long gamePlayerId = ((Number) player.get("id")).longValue();
            long recipientUserId = ((Number) player.get("user_id")).longValue();
            long shuffleSeed = ((Number) player.get("shuffle_seed")).longValue();
            Map<String, Object> firstQuestion = gameQuestions.get(0);
            if(shuffleQuestions){
                List<Map<String, Object>> shuffledQuestions = new ArrayList<>(gameQuestions);
                Collections.shuffle(shuffledQuestions, new Random(shuffleSeed));
                firstQuestion = shuffledQuestions.get(0);
            }
            QuestionView question = openRound(gameId, gamePlayerId, firstQuestion, 0, questionCount);
            firstQuestions.put(recipientUserId, question);

        }
        int updateRooms = db.update("update rooms set status = 'PLAYING' where id = ? and status = 'WAITING'", roomId );
        String mode = (String) room.get("mode");
        long startsAt = startedAt.toInstant(ZoneOffset.UTC).toEpochMilli();
        require(updateRooms == 1, "ROOM_NOT_WAITING", "Phòng không còn ở trạng thái chờ. ");
        GameStartedPayload gameStarted = new GameStartedPayload(gameId, mode, questionCount, startsAt, quizTitle, hostId, hostPlays);
        return new StartGameResult(gameStarted, firstQuestions);
    }
    private QuestionView openNextRound(String gameId, long gamePlayerId, long gameQuestionId){
        long shuffleSeed = ((Number) db.queryForObject("select shuffle_seed from game_players where id = ?", Long.class, gamePlayerId)).longValue();
        boolean shuffleQuestions = db.queryForObject("select shuffle_questions from games where id = ?", Boolean.class, gameId);
        List<Map<String, Object>> gameQuestions = db.queryForList("select * from game_questions where game_id = ? order by position", gameId);
        List<Map<String, Object>> orderedQuestions = new ArrayList<>(gameQuestions);
        if(shuffleQuestions){
            Collections.shuffle(orderedQuestions, new Random(shuffleSeed));
        }
        int currentIndex = - 1;
        for(int i = 0; i < orderedQuestions.size(); i++){
            long candidateQuestionId = ((Number) orderedQuestions.get(i).get("id")).longValue();
            if(candidateQuestionId == gameQuestionId) {
                currentIndex = i;
                break;
            }
        }
        require(currentIndex >= 0, "INVALID_QUIZ_SET", "Không tìm thấy câu vừa chấm trong danh sách câu hỏi của trận.");
        int nextIndex = currentIndex + 1;
        boolean hasNextQuestion = nextIndex < orderedQuestions.size();
        QuestionView nextQuestion = null;
        if(hasNextQuestion){
            Map<String, Object> nextQuestionRow = orderedQuestions.get(nextIndex);
            nextQuestion = openRound(gameId, gamePlayerId, nextQuestionRow, nextIndex, orderedQuestions.size());
        }
        return nextQuestion;
    }
    private boolean completePlayer(String gameId, long gamePlayerId){
        int updatedPlayers = db.update("update game_players set status = 'COMPLETED', completed_at = UTC_TIMESTAMP(3) where id = ? and game_id = ? and status = 'PLAYING'", gamePlayerId, gameId);
        return updatedPlayers == 1;
    }
    @Transactional
    public boolean leaveGame(String roomId, String gameId, long user, Long target, boolean end) {
        var hosts = db.queryForList("""
                select r.host_user_id from games g join rooms r on r.id = g.room_id
                join room_members m on m.room_id = r.id and m.user_id = ? and m.status = 'JOINED'
                where g.id = ? and r.id = ? and r.status = 'PLAYING' and g.status = 'RUNNING' for update
                """, Long.class, user, gameId, roomId);
        require(!hosts.isEmpty(), "BAD_REQUEST", "Bạn không còn ở trong trận này.");
        boolean host = hosts.get(0) == user;
        require(host == end, "FORBIDDEN", end ? "Chỉ chủ phòng được kết thúc trận." : "Chủ phòng chỉ có thể kết thúc trận.");
        require(target == null, "BAD_REQUEST", "Không thể chuyển quyền khi đang chơi.");
        if (end) {
            db.update("update player_rounds set status='CANCELLED', cancel_reason='HOST_ENDED', closed_at=UTC_TIMESTAMP(3) where game_id=? and status='ACTIVE'", gameId);
            db.update("update game_players set status='COMPLETED', completed_at=UTC_TIMESTAMP(3), disconnected_at=null where game_id=? and status in ('PLAYING','DISCONNECTED')", gameId);
        } else {
            db.update("""
                    update player_rounds pr join game_players gp on gp.id=pr.game_player_id
                    set pr.status='CANCELLED', pr.cancel_reason='PLAYER_LEFT', pr.closed_at=UTC_TIMESTAMP(3)
                    where gp.game_id=? and gp.user_id=? and pr.status='ACTIVE'
                    """, gameId, user);
            db.update("update game_players set status='LEFT', left_at=UTC_TIMESTAMP(3), disconnected_at=null, completed_at=null where game_id=? and user_id=?", gameId, user);
            db.update("update room_members set status='LEFT', left_at=UTC_TIMESTAMP(3) where room_id=? and user_id=? and status='JOINED'", roomId, user);
        }
        return finishGameIfReady(gameId);
    }
    private boolean finishGameIfReady(String gameId){
        int updatedGames = db.update("update games g set g.status = 'FINISHED', g.ended_at = UTC_TIMESTAMP(3)" +
                "where g.id = ? and g.status = 'RUNNING' and not exists(select 1 from game_players p where p.game_id = g.id and p.status in('PLAYING', 'DISCONNECTED'))", gameId);
        if(updatedGames == 0) {
            return false;
        }
        db.update("""
                        update game_players gp
                        join (select id, rank() over (order by total_score desc) rank_no
                        from game_players 
                        where game_id = ?)
                        ranked on ranked.id = gp.id
                        set gp.final_rank = ranked.rank_no
                        """,gameId);
        db.update("""
                        update rooms r
                        join games g on g.room_id = r.id
                        set r.status = 'WAITING'
                        where g.id = ? and r.status = 'PLAYING'
                    """, gameId);
        return true;
    }
    private QuestionView openRound(String gameId, long gamePlayerId,Map<String, Object> questionRow, int index, long questionCount){
        long gameQuestionId = ((Number) questionRow.get("id")).longValue();
        int timeLimitMs = ((Number) questionRow.get("time_limit_ms")).intValue();
        String roundId = UUID.randomUUID().toString();
        LocalDateTime roundStartedAt = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime deadlineAt = roundStartedAt.plus(timeLimitMs, ChronoUnit.MILLIS);
        db.update("insert into player_rounds(id, game_id, game_player_id, game_question_id, started_at, deadline_at)" +
                "values(?, ?, ?, ?, ?,  ?)", roundId, gameId, gamePlayerId, gameQuestionId, roundStartedAt, deadlineAt);
        return questionView(questionRow, roundId, index, questionCount, roundStartedAt.toInstant(ZoneOffset.UTC).toEpochMilli(),
                deadlineAt.toInstant(ZoneOffset.UTC).toEpochMilli());
    }
    private QuestionView questionView(Map<String, Object> questionRow, String roundId, int index, long questionCount,
                                      long startedAtMs, long deadlineAtMs) {
        // The same player round is loaded again on reconnect, so its ID gives a stable shuffle.
        var choices = db.queryForList("""
                select c.id, c.content_snapshot content
                from game_choices c
                join game_questions q on q.id = c.game_question_id
                join games g on g.id = q.game_id
                where c.game_question_id = ?
                order by case when g.shuffle_choices then sha2(concat(?, ':', c.id), 256) end, c.position
                """, questionRow.get("id"), roundId);
        String type = questionRow.get("type").toString();
        String content = questionRow.get("content_snapshot").toString();
        String imageUrl = (String) questionRow.get("image_url");
        int points =( (Number) questionRow.get("points")).intValue();
        return new QuestionView(roundId, index, questionCount, type, content, imageUrl, points,
                ((Number) questionRow.get("time_limit_ms")).intValue(), choices, startedAtMs, deadlineAtMs);
    }
}
