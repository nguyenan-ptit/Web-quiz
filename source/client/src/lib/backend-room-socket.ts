import { RoomConnection, type Room as WireRoom, type Event } from '../connection';
import type { ClientMessage } from '../protocol';
import type { ChatMessage, LeaderboardEntry, Room } from '../types';
import { useAuth } from '../store/auth';
import { initialLive, navigateTo, notify, pushLog, useLive, type ConnStatus } from '../store/live';
import { toUser } from './auth-api';

function toRoom(room: WireRoom): Room {
  return {
    ...room, id: room.roomId, roomVersion: room.roomVersion,
    status: room.status as Room['status'], visibility: room.visibility as Room['visibility'],
    quizSetId: room.quizSetId, mode: 'SELF_PACED', questionTimeMs: room.questionTimeMs,
    shuffleQuestions: true, shuffleChoices: true, streakBonus: false, createdAt: '',
    members: room.members.map((member) => ({ ...member, status: 'JOINED', joinedAt: '' })),
  };
}

const NO_MESSAGES: ChatMessage[] = [];

const statuses: Record<string, ConnStatus> = {
  idle: 'IDLE', connecting: 'CONNECTING', connected: 'OPEN', reconnecting: 'RECONNECTING', expired: 'CLOSED', replaced: 'REPLACED',
};

/** Adapt the real room backend to the existing Router/Zustand screens. */
export class BackendRoomSocket {
  private lastEvent = '';
  private transport = new RoomConnection((dir, type, body) => {
    if (dir === 'in') this.lastEvent = type;
    pushLog(dir, type, body);
  }, (event) => this.handleEvent(event));
  private token: string | null = null;
  private lastMessage = '';

  constructor() {
    this.transport.subscribe(() => {
      const state = this.transport.getSnapshot();
      const previous = useLive.getState().room;
      useLive.setState({
        status: statuses[state.status], pending: state.pending,
        me: state.user ? toUser(state.user) : null,
        room: state.room ? toRoom(state.room) : null,
        // Chỉ hiện tin của đúng phòng đang ở, để rời phòng A sang B không lẫn tin.
        messages: state.chat && state.room && state.chat.roomId === state.room.roomId ? state.chat.messages : NO_MESSAGES,
      });
      if (state.message && state.message !== this.lastMessage) notify(state.message, 'info');
      this.lastMessage = state.message;
      // Leave/kick/closed is acknowledged before navigating away.
      if (previous && !state.room && ['ROOM_LEFT', 'ROOM_CLOSED', 'MEMBER_KICKED'].includes(this.lastEvent)) navigateTo('/lobby');
    });
  }

  connect(token: string) {
    const user = useAuth.getState().user;
    if (!user) return;
    this.token = token;
    this.transport.start(token, { userId: user.id, displayName: user.displayName, isGuest: user.isGuest });
  }
  disconnect() {
    this.token = null;
    this.transport.stop();
    useLive.setState({ ...initialLive });
  }
  reconnectNow() {
    if (!this.token) return;
    this.transport.reconnectNow();
  }
  subscribeLobby() { useLive.setState({ lobbyWanted: true, lobby: [] }); }
  unsubscribeLobby() { useLive.setState({ lobbyWanted: false }); }
  private handleEvent(event : Event){
    if(event.type === 'GAME_STARTED'){
      const payload = event.payload;
      useLive.setState({
        serverOffset: event.serverTime - Date.now(),
        game:{
          gameId: payload.gameId,
          mode: payload.mode,
          quizTitle: payload.quizTitle,
          questionCount: payload.questionCount,
          startsAt: payload.startsAt,
          question: null,
          answer: null,
          liveResult: null,
          totalScore: 0,
          leaderboard: [],
          finishedSelf: false,
          standings: null,
          history: [],
        },
      });
      navigateTo('/play');
      return;
    }
    if(event.type === 'QUESTION_STARTED'){
      const game = useLive.getState().game;
      if (!game) return;
      useLive.setState({
        game: {
          ...game,
          question: event.payload.question,
          answer: null,
          liveResult: null,
          startsAt: null,
        },
      });
      return;
    }
    if(event.type ==='PLAYER_FINISHED'){
      const game = useLive.getState().game;
      if(!game) return;
      useLive.setState({
        game:{
          ...game,
          finishedSelf: true,
          question: null,
          totalScore: event.payload.totalScore,
        },
      });
      return;

    }
    if (event.type === 'LEADERBOARD_UPDATED') {
      const game = useLive.getState().game;
      if(!game) return;
      const entries: LeaderboardEntry[] = event.payload.entries;
      useLive.setState({
        game: {
          ...game,
          leaderboard: entries,
        },
      });
      return;
    }
    if (event.type === 'GAME_FINISHED') {
      const game = useLive.getState().game;
      const payload = event.payload;
      if (!game || game.gameId !== payload.gameId) return;

      useLive.setState({
        game: {
          ...game,
          question: null,
          standings: payload.standings,
          leaderboard: payload.standings,
        },
      });
      return;
    }
    if (event.type !== 'ANSWER_RECORDED' && event.type !== 'QUESTION_TIMED_OUT') return;
    const payload = event.payload;
    const game = useLive.getState().game;
    const isTimeout = event.type === 'QUESTION_TIMED_OUT';
    if(!game || !game.question ) return;
    if(game.question.roundId !== payload.roundId) return;
    let choiceIds: number[] = [];
    if(game.answer && game.answer.roundId === payload.roundId){
      choiceIds = game.answer.choiceIds;
    }
    useLive.setState({
      game: {
        ...game,
        totalScore: payload.totalScore,
        answer: {
          roundId: payload.roundId,
          choiceIds: choiceIds,
          pending: false,
          result: isTimeout ? 'TIMEOUT' :  payload.result,
          score: payload.score,
          bonus: isTimeout ? 0 : payload.bonus,
          streak: isTimeout ? 0 : payload.streak
        }
      },
    });
  }
  private async command(type: string, payload: object = {}): Promise<boolean> {
    useLive.setState({ roomError: null });
    try {
      await this.transport.send(type, payload);
      return true;
    } catch (error) {
      const message = (error as Error).message;
      useLive.setState({ roomError: message });
      notify(message, 'error');
      return false;
    }
  }
  async createRoom(title: string, visibility: 'PUBLIC' | 'PRIVATE', password: string | null, displayName?: string, maxPlayers = 20) {
    const ok = await this.command('CREATE_ROOM', {
      title, visibility, password, maxPlayers,
      displayName: displayName ?? useAuth.getState().user?.displayName,
    });
    const room = useLive.getState().room;
    if (ok && room) navigateTo(`/rooms/${room.roomCode}`);
    return ok;
  }
  async joinRoom(roomCode: string, password?: string, displayName?: string) {
    const ok = await this.command('JOIN_ROOM', {
      roomCode: roomCode.trim().toUpperCase(), password,
      displayName: displayName ?? useAuth.getState().user?.displayName,
    });
    const room = useLive.getState().room;
    if (ok && room) navigateTo(`/rooms/${room.roomCode}`);
    return ok;
  }
  /** Gửi tin; trả về true khi server đã lưu. Lỗi hiện một lần qua thông báo chung của kết nối. */
  async sendChat(content: string): Promise<boolean> {
    try {
      await this.transport.send('SEND_CHAT', { content });
      return true;
    } catch (error) {
      // Lỗi từ server đã được đặt vào message; lỗi phía client (mất kết nối, đang chờ) thì chưa.
      this.transport.message((error as Error).message);
      return false;
    }
  }
  leaveRoom() { return useLive.getState().room ? this.command('LEAVE_ROOM') : Promise.resolve(true); }
  send(message: ClientMessage, _silent = false): string | null {
    if (message.type === 'KICK_MEMBER' || message.type === 'TRANSFER_HOST') {
      void this.command(message.type, { targetUserId: message.payload.userId });
      return message.type;
    }
    if(message.type === 'SUBMIT_ANSWER'){
      void this.command(message.type, message.payload)
      return message.type;
    }
    if(message.type === 'UPDATE_ROOM_CONFIG'){
      void this.command(message.type, message.payload);
      return message.type;
    }
    if(message.type === 'START_GAME'){
      void this.command(message.type);
      return message.type;
    }
    notify('Chức năng này chưa được backend hỗ trợ.', 'warn');
    return null;
  }
}
