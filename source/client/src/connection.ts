import type { ChatMessage } from './types';
export type User = { userId: number; displayName: string; isGuest: boolean };
export type Member = User & { online: boolean };
export type Room = {
  roomId: string;
  roomCode: string;
  title: string;
  status: string;
  visibility: string;
  hasPassword: boolean;
  hostUserId: number;
  maxPlayers: number;
  memberCount: number;
  members: Member[];
  roomVersion: number;
  quizSetId: number | null;
  questionTimeMs: number;
  shuffleChoices: boolean;
  /** true: mọi câu dùng thời gian của phòng; false: câu có thời gian riêng trong đề thì dùng thời gian đó. */
  useRoomTime: boolean;
};
export type Event = { type: string; requestId: string | null; serverTime: number; payload: any };
/** Tin chat gắn với roomId: CHAT_HISTORY có thể đến trước ROOM_STATE nên không phụ thuộc vào room. */
export type Chat = { roomId: string; messages: ChatMessage[] };
export type State = {
  user: User | null;
  room: Room | null;
  chat: Chat | null;
  status: 'idle' | 'connecting' | 'connected' | 'reconnecting' | 'expired' | 'replaced';
  message: string;
  pending: boolean;
};
type Pending = {
  frame: string;
  resolve: () => void;
  reject: (e: Error) => void;
  timer: ReturnType<typeof setTimeout>;
};
export class RoomConnection {
  constructor(
    private log: (dir: 'in' | 'out', type: string, body: unknown) => void = () => {},
    private onEvent: (event: Event) => void = () => {},
  ) {}
  private write(ws: WebSocket, frame: string) {
    const message = JSON.parse(frame);
    this.log('out', message.type, message);
    ws.send(frame);
  }
  private state: State = {
    user: null,
    room: null,
    chat: null,
    status: 'idle',
    message: '',
    pending: false,
  };
  private listeners = new Set<() => void>();
  private socket?: WebSocket;
  private token = '';
  private stopped = true;
  private retry = 0;
  private retryTimer?: ReturnType<typeof setTimeout>;
  private heartbeat?: ReturnType<typeof setInterval>;
  private shutdown?: ReturnType<typeof setTimeout>;
  private pending = new Map<string, Pending>();
  getSnapshot = () => this.state;
  subscribe = (fn: () => void) => {
    clearTimeout(this.shutdown);
    this.listeners.add(fn);
    return () => {
      this.listeners.delete(fn);
      if (!this.listeners.size) this.shutdown = setTimeout(() => this.stop(), 0);
    };
  };
  private update(patch: Partial<State>) {
    this.state = { ...this.state, ...patch };
    this.listeners.forEach((f) => f());
  }
  /** Gộp tin theo id trong cùng phòng: vào lại phòng thì lịch sử và tin mới không bị lặp. */
  private mergeChat(roomId: string, incoming: ChatMessage[]) {
    const byId = new Map(
      (this.state.chat?.roomId === roomId ? this.state.chat.messages : []).map((m) => [m.id, m]),
    );
    for (const m of incoming) byId.set(m.id, { ...m, roomId });
    this.update({
      chat: { roomId, messages: [...byId.values()].sort((a, b) => a.id - b.id).slice(-200) },
    });
  }
  message(message: string) {
    this.update({ message });
  }
  start(token: string, user: User) {
    if (!this.stopped && this.token === token) return;
    this.stop();
    this.token = token;
    this.stopped = false;
    this.retry = 0;
    this.update({ user, room: null, chat: null, message: '', status: 'connecting' });
    this.connect();
  }
  reconnectNow() {
    if (!this.token || !this.state.user) return;
    clearTimeout(this.retryTimer);
    clearInterval(this.heartbeat);
    const previous = this.socket;
    this.socket = undefined;
    previous?.close();
    this.stopped = false;
    this.retry = 0;
    this.update({ status: 'reconnecting' });
    this.connect();
  }
  private connect() {
    if (this.stopped) return;
    const ws = new WebSocket(
      `${location.protocol === 'https:' ? 'wss:' : 'ws:'}//${location.host}/ws`,
    );
    this.socket = ws;
    let authed = false;
    ws.onopen = () => {
      if (this.socket !== ws) return;
      this.write(
        ws,
        JSON.stringify({
          type: 'AUTH',
          requestId: crypto.randomUUID(),
          payload: { token: this.token },
        }),
      );
    };
    ws.onmessage = ({ data }) => {
      if (this.socket !== ws || this.stopped) return;
      let e: Event;
      try {
        e = JSON.parse(data);
      } catch {
        return;
      }
      this.log('in', e.type, e);
      this.onEvent(e);
      if (e.type === 'AUTH_OK') {
        authed = true;
        this.retry = 0;
        this.update({ user: e.payload, room: null, status: 'connected' });
        this.heartbeat = setInterval(() => {
          if (ws.readyState === WebSocket.OPEN)
            this.write(
              ws,
              JSON.stringify({ type: 'PING', requestId: crypto.randomUUID(), payload: {} }),
            );
        }, 10000);
        this.pending.forEach((p) => this.write(ws, p.frame));
      } else if (e.type === 'ROOM_STATE' || e.type === 'ROOM_UPDATED') {
        const next = e.payload as Room;
        const current = this.state.room;
        if (!current || current.roomId !== next.roomId || next.roomVersion >= current.roomVersion)
          this.update({ room: next });
      } else if (['ROOM_LEFT', 'ROOM_CLOSED', 'MEMBER_KICKED'].includes(e.type)) {
        if (!this.state.room || !e.payload.roomId || e.payload.roomId === this.state.room.roomId)
          this.update({ room: null, chat: null, message: e.payload.reason });
      } else if (e.type === 'CHAT_HISTORY') {
        this.mergeChat(e.payload.roomId, e.payload.messages);
      } else if (e.type === 'CHAT_MESSAGE') {
        this.mergeChat(e.payload.roomId, [e.payload.message]);
      } else if (e.type === 'SESSION_REPLACED') {
        this.terminal('replaced', 'Kết nối bị thay thế bởi cửa sổ khác.');
      } else if (e.type === 'ERROR') {
        this.update({ message: e.payload.message });
        if (e.payload.code === 'UNAUTHENTICATED') this.terminal('expired', e.payload.message);
      }
      if (e.requestId) {
        const p = this.pending.get(e.requestId);
        if (p) {
          clearTimeout(p.timer);
          this.pending.delete(e.requestId);
          this.update({ pending: this.pending.size > 0 });
          if (e.type === 'ERROR') p.reject(new Error(e.payload.message));
          else p.resolve();
        }
      }
    };
    ws.onerror = () => ws.close();
    ws.onclose = (e) => {
      if (this.socket !== ws || this.stopped) return;
      clearInterval(this.heartbeat);
      if (e.code === 4002) {
        this.terminal('replaced', 'Kết nối bị thay thế bởi cửa sổ khác.');
        return;
      }
      if (e.code === 4001) {
        this.terminal('expired', 'Phiên không còn hợp lệ. Vui lòng đăng nhập lại.');
        return;
      }
      this.update({
        status: 'reconnecting',
        ...(!authed ? { message: 'Chưa kết nối được máy chủ. Đang thử lại…' } : {}),
      });
      this.retryTimer = setTimeout(() => this.connect(), Math.min(1000 * 2 ** this.retry++, 8000));
    };
  }
  private terminal(status: 'expired' | 'replaced', message: string) {
    this.stop();
    this.update({ status, message, room: null, chat: null });
    if (status === 'expired') localStorage.removeItem('quiz.token');
  }
  stop() {
    this.stopped = true;
    clearTimeout(this.retryTimer);
    clearInterval(this.heartbeat);
    const s = this.socket;
    this.socket = undefined;
    s?.close();
    this.pending.forEach((p) => {
      clearTimeout(p.timer);
      p.reject(new Error('Kết nối đã kết thúc.'));
    });
    this.pending.clear();
    this.update({ pending: false });
  }
  sendLobbySubscription(wanted: boolean) {
    const ws = this.socket;
    if (this.state.status !== 'connected' || ws?.readyState !== WebSocket.OPEN) return;
    const type = wanted ? 'LOBBY_SUBSCRIBE' : 'LOBBY_UNSUBSCRIBE';
    this.write(ws, JSON.stringify({ type, requestId: crypto.randomUUID(), payload: {} }));
  }

  send(type: string, payload: object = {}) {
    if (this.state.status !== 'connected' || this.socket?.readyState !== WebSocket.OPEN)
      throw new Error('Vui lòng chờ kết nối được khôi phục.');
    if (this.pending.size) throw new Error('Đang xử lý yêu cầu trước đó.');
    const id = crypto.randomUUID(),
      frame = JSON.stringify({ type, requestId: id, payload });
    // Synchronous failure means the frame was never sent. The promise tracks its acknowledgement.
    this.write(this.socket, frame);
    return new Promise<void>((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pending.delete(id);
        this.update({
          pending: false,
          message: 'Chưa nhận được phản hồi. Kiểm tra trạng thái phòng trước khi thử lại.',
        });
        reject(new Error('Hết thời gian chờ phản hồi.'));
      }, 30000);
      this.pending.set(id, { frame, resolve, reject, timer });
      this.update({ message: '', pending: true });
    });
  }
}
