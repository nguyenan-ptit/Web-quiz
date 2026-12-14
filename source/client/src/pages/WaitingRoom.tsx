import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Avatar, Modal, PageHeader, Spinner, Toggle } from '../components/ui';
import { QrCode } from '../components/QrCode';
import { Chat } from '../components/Chat';
import { quizSetApi } from '../lib/quiz-api';
import { isLocalOnly, publicUrl } from '../lib/public-url';
import { StartGameControl } from '../components/StartGameControl';
import { Icon } from '../components/icons';
import { quizSocket } from '../lib/socket';
import { useAuth } from '../store/auth';
import { notify, useLive } from '../store/live';
import { loadRoomName, saveRoomName } from '../lib/room-name';
import type { RoomMember, Room } from '../types';

function RoomConfigForm({ room, disabled }: { room: Room; disabled: boolean }) {
  const [shuffleChoices, setShuffleChoices] = useState(room.shuffleChoices);
  const [seconds, setSeconds] = useState(String(room.questionTimeMs / 1000));
  const [useRoomTime, setUseRoomTime] = useState(room.useRoomTime ?? false);
  const [selectQuizSetId, setSelectedQuizSetId] = useState(String(room.quizSetId ?? ''));
  // Bộ đề được chọn: của mình hoặc công khai, có ít nhất 1 câu (BR08).
  const { data: quizSets = [], isLoading: loadingSets } = useQuery({
    queryKey: ['quiz-sets', 'selectable'],
    queryFn: quizSetApi.selectable,
  });
  function handleSave(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const quizSetId = Number(selectQuizSetId);
    if (!Number.isSafeInteger(quizSetId) || quizSetId <= 0) return;
    const questionTimeMs = Number(seconds) * 1000;
    if (!Number.isInteger(questionTimeMs) || questionTimeMs < 5000 || questionTimeMs > 300000) {
      return;
    }
    quizSocket.send({
      type: 'UPDATE_ROOM_CONFIG',
      payload: { quizSetId, questionTimeMs, shuffleChoices, useRoomTime },
    });
  }
  return (
    <section className="panel">
      <h2 className="panel-title">Cấu hình trận</h2>
      <form className="form" onSubmit={handleSave}>
        <label className="field">
          <span className="field-label">Bộ đề</span>

          <select
            value={selectQuizSetId}
            onChange={(event) => setSelectedQuizSetId(event.target.value)}
          >
            <option value="">
              {loadingSets
                ? 'Đang tải bộ đề…'
                : quizSets.length
                  ? 'Chọn bộ đề'
                  : 'Chưa có bộ đề nào có câu hỏi'}
            </option>
            {quizSets.map((set) => (
              <option key={set.id} value={String(set.id)}>
                {set.title} · {set.questionCount} câu
                {set.visibility === 'PRIVATE' ? ' (riêng tư)' : ` · ${set.ownerName}`}
              </option>
            ))}
          </select>
        </label>
        <fieldset className="field">
          <legend className="field-label">Nguồn thời gian mỗi câu</legend>
          <div className="segmented" role="radiogroup" aria-label="Nguồn thời gian mỗi câu">
            {[
              { value: false, label: 'Theo đề' },
              { value: true, label: 'Theo cấu hình phòng' },
            ].map((option) => (
              <button
                key={option.label}
                type="button"
                role="radio"
                aria-checked={useRoomTime === option.value}
                className={useRoomTime === option.value ? 'active' : ''}
                disabled={disabled}
                onClick={() => setUseRoomTime(option.value)}
              >
                {option.label}
              </button>
            ))}
          </div>
          <span className="field-hint">
            {useRoomTime
              ? 'Mọi câu dùng thời gian bên dưới, bỏ qua thời gian riêng đã đặt trong đề.'
              : 'Câu có thời gian riêng trong đề dùng thời gian đó; câu để trống dùng thời gian bên dưới.'}
          </span>
        </fieldset>
        <label className="field">
          <span className="field-label">Thời gian mỗi câu (giây)</span>
          <input
            type="number"
            min={5}
            max={300}
            required
            value={seconds}
            onChange={(event) => setSeconds(event.target.value)}
          />
        </label>
        <Toggle
          label="Xáo thứ tự đáp án"
          checked={shuffleChoices}
          onChange={setShuffleChoices}
          disabled={disabled}
        />
        <button
          className="btn btn-primary"
          type="submit"
          disabled={disabled || selectQuizSetId === ''}
        >
          Lưu cấu hình
        </button>
      </form>
      <div className="start-bar">
        <StartGameControl
          disabled={disabled || room.quizSetId === null}
          hasOtherPlayer={room.members.some(
            (m) => m.userId !== room.hostUserId && m.status === 'JOINED',
          )}
        />
      </div>
    </section>
  );
}

/** Mời bạn: mã 6 ký tự, liên kết và mã QR mở thẳng trang vào phòng. */
function InvitePanel({ roomCode, onCopy }: { roomCode: string; onCopy: () => void }) {
  const url = publicUrl(`/rooms/${roomCode}`);
  const localOnly = isLocalOnly();
  const copyLink = async () => {
    try {
      await navigator.clipboard.writeText(url);
      notify('Đã sao chép liên kết vào phòng.', 'success');
    } catch {
      notify('Không thể sao chép. Hãy chọn liên kết để sao chép thủ công.', 'warn');
    }
  };
  return (
    <section className="panel join-panel invite-panel">
      <h2 className="panel-title">Mời bạn bè</h2>
      <p className="note">Quét mã QR bằng camera điện thoại, hoặc gửi mã 6 ký tự.</p>
      <div className="invite-qr">
        <QrCode value={url} label={`Mã QR vào phòng ${roomCode}`} />
      </div>
      {localOnly && (
        <p className="field-hint">
          Mã QR đang trỏ về localhost nên thiết bị khác không mở được. Đặt VITE_PUBLIC_URL trong
          .env (vd URL Cloudflare Tunnel) hoặc mở trang bằng IP mạng LAN.
        </p>
      )}
      <div className="invite-code mono">{roomCode}</div>
      <div className="invite-actions">
        <button className="btn btn-primary" onClick={onCopy}>
          <Icon name="copy" /> Sao chép mã
        </button>
        <button className="btn" onClick={() => void copyLink()}>
          <Icon name="link" /> Sao chép liên kết
        </button>
      </div>
    </section>
  );
}

export default function WaitingRoom() {
  const { code = '' } = useParams();
  const targetCode = code.toUpperCase();
  const { room, status, pending, roomError, messages } = useLive();
  const user = useAuth((s) => s.user)!;
  const [password, setPassword] = useState('');
  const [name, setName] = useState(() => loadRoomName(user));
  const [confirm, setConfirm] = useState<{ kind: 'kick' | 'host'; member: RoomMember } | null>(
    null,
  );
  const tried = useRef('');
  const disabled = pending || status !== 'OPEN';
  useEffect(() => {
    if (status !== 'OPEN' || room || tried.current === targetCode) return;
    const timer = setTimeout(() => {
      if (useLive.getState().room) return;
      tried.current = targetCode;
      void quizSocket.joinRoom(targetCode, undefined, name.trim());
    }, 400);
    return () => clearTimeout(timer);
  }, [status, room, targetCode, name]);
  const retry = (e: FormEvent) => {
    e.preventDefault();
    if (disabled || !name.trim()) return;
    saveRoomName(user.id, name);
    void quizSocket.joinRoom(targetCode, password || undefined, name.trim());
  };
  if (!room || room.roomCode !== targetCode)
    return (
      <div className="page narrow">
        <section className="panel join-panel">
          <h1 className="panel-title">Vào phòng {targetCode}</h1>
          {room ? (
            <>
              <p className="note">
                Bạn đang ở phòng {room.roomCode}. Hãy rời phòng hiện tại trước khi vào phòng khác.
              </p>
              <Link className="btn" to={`/rooms/${room.roomCode}`}>
                Quay lại phòng hiện tại
              </Link>
            </>
          ) : (
            <>
              {disabled && (
                <Spinner label={pending ? 'Đang vào phòng…' : 'Đang kết nối máy chủ…'} />
              )}
              <form className="form" onSubmit={retry}>
                <label className="field">
                  <span className="field-label">Tên trong phòng</span>
                  <input
                    name="displayName"
                    value={name}
                    onChange={(e) => setName(e.target.value)}
                    maxLength={50}
                    required
                    autoComplete="nickname"
                  />
                </label>
                <label className="field">
                  <span className="field-label">Mật khẩu phòng (nếu có)</span>
                  <input
                    name="password"
                    type="password"
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    maxLength={72}
                    autoComplete="new-password"
                  />
                </label>
                {roomError && (
                  <p className="field-error" role="alert">
                    {roomError}
                  </p>
                )}
                <button className="btn btn-primary" disabled={disabled || !name.trim()}>
                  Vào phòng
                </button>
              </form>
            </>
          )}
          <Link className="btn btn-quiet" to="/lobby">
            Về sảnh
          </Link>
        </section>
      </div>
    );
  const isHost = room.hostUserId === user.id;
  // Khi trận đang chạy, server từ chối rời phòng/mời ra/trao quyền (ROOM_NOT_WAITING):
  // khóa các nút đó và chỉ đường về màn hình trận.
  const playing = room.status === 'PLAYING';
  const actionsDisabled = disabled || playing;
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(room.roomCode);
      notify('Đã sao chép mã phòng.', 'success');
    } catch {
      notify('Không thể sao chép. Hãy chọn mã phòng để sao chép thủ công.', 'warn');
    }
  };
  return (
    <div className="page">
      <PageHeader
        kicker={`${playing ? 'Đang chơi' : 'Phòng chờ'} · ${room.visibility === 'PRIVATE' ? 'Riêng tư' : 'Công khai'}${room.hasPassword ? ' · Có mật khẩu' : ''}`}
        title={room.title}
        sub="Chia sẻ mã phòng để mời bạn bè cùng tham gia."
        actions={
          <>
            <button
              className="code-stamp"
              onClick={() => void copy()}
              aria-label={`Sao chép mã phòng ${room.roomCode}`}
            >
              <span className="code-stamp-label">Mã phòng</span>
              <span className="code-stamp-value mono">{room.roomCode}</span>
              <Icon name="copy" />
            </button>
            {playing ? (
              <Link className="btn btn-primary" to="/play">
                Vào màn hình trận
              </Link>
            ) : (
              <button
                className="btn btn-quiet"
                disabled={disabled}
                onClick={() => void quizSocket.leaveRoom()}
              >
                Rời phòng
              </button>
            )}
          </>
        }
      />
      <div className="waiting-grid">
        <div className="waiting-main">
          <section className="panel" aria-labelledby="members-title">
            <div className="panel-head">
              <h2 id="members-title" className="panel-title">
                Người chơi{' '}
                <span className="num muted">
                  {room.members.length}/{room.maxPlayers}
                </span>
              </h2>
              <span className="muted small">
                {room.members.filter((m) => m.online).length} trực tuyến
              </span>
            </div>
            <ul className="member-list">
              {room.members.map((member) => (
                <li
                  key={member.userId}
                  className={`member ${member.userId === user.id ? 'is-me' : ''}`}
                >
                  <Avatar name={member.displayName} id={member.userId} />
                  <div className="member-main">
                    <div className="member-name truncate">
                      {member.displayName}
                      {member.userId === user.id && <span className="muted"> (bạn)</span>}
                    </div>
                    <div className="member-meta">
                      {member.userId === room.hostUserId && (
                        <span className="host-mark">
                          <Icon name="crown" size={13} /> chủ phòng
                        </span>
                      )}
                      {member.isGuest && <span>khách</span>}
                      <span>{member.online ? 'Trực tuyến' : 'Đang chờ kết nối lại'}</span>
                    </div>
                  </div>
                  {isHost && !playing && member.userId !== user.id && (
                    <div className="member-actions">
                      {!member.isGuest && member.online && (
                        <button
                          className="btn btn-xs btn-quiet"
                          disabled={disabled}
                          onClick={() => setConfirm({ kind: 'host', member })}
                        >
                          Trao quyền
                        </button>
                      )}
                      <button
                        className="btn btn-xs btn-danger-quiet"
                        disabled={disabled}
                        onClick={() => setConfirm({ kind: 'kick', member })}
                      >
                        Mời ra
                      </button>
                    </div>
                  )}
                </li>
              ))}
            </ul>
            <p className="seats-left">
              {room.members.length < room.maxPlayers
                ? `Còn ${room.maxPlayers - room.members.length} chỗ trống`
                : 'Phòng đã đủ người'}
            </p>
            {roomError && (
              <p className="field-error waiting-error" role="alert">
                {roomError}
              </p>
            )}
          </section>
          <section className="panel chat-panel" aria-labelledby="chat-title">
            <div className="panel-head">
              <h2 id="chat-title" className="panel-title">
                Trò chuyện
              </h2>
              <span className="muted small">Tối đa 5 tin mỗi 10 giây</span>
            </div>
            <Chat
              messages={messages}
              meId={user.id}
              disabled={room.status !== 'WAITING' || status !== 'OPEN'}
              disabledHint={status !== 'OPEN' ? 'Đang kết nối lại…' : 'Chat tạm khóa khi đang chơi'}
              busy={pending}
              onSend={(content) => quizSocket.sendChat(content)}
            />
          </section>
        </div>
        <aside className="lobby-side">
          {isHost && room.status === 'WAITING' && (
            <RoomConfigForm
              key={`${room.id}-${room.quizSetId}-${room.questionTimeMs}-${room.shuffleChoices}-${room.useRoomTime}`}
              room={room}
              disabled={disabled}
            />
          )}
          {!isHost && (
            <p className="note">
              Xáo thứ tự đáp án: {room.shuffleChoices ? 'Bật' : 'Tắt'}
              <br />
              Thời gian mỗi câu:{' '}
              {room.useRoomTime
                ? `${room.questionTimeMs / 1000} giây cho mọi câu`
                : `theo đề (câu để trống: ${room.questionTimeMs / 1000} giây)`}
            </p>
          )}
          <InvitePanel roomCode={room.roomCode} onCopy={() => void copy()} />
          <section className="panel panel-quiet">
            <h2 className="panel-title">Thông tin phòng</h2>
            <dl className="rules">
              <dt>Chủ phòng</dt>
              <dd>{room.members.find((m) => m.userId === room.hostUserId)?.displayName}</dd>
              <dt>Quyền của bạn</dt>
              <dd>
                {isHost
                  ? 'Quản lý thành viên, chuyển quyền và rời phòng.'
                  : 'Thành viên phòng chờ.'}
              </dd>
              <dt>Khi chủ phòng rời</dt>
              <dd>
                Quyền được chuyển cho tài khoản thành viên đang trực tuyến. Phòng đóng nếu không có
                người phù hợp.
              </dd>
            </dl>
          </section>
        </aside>
      </div>
      {confirm && (
        <Modal
          title={
            confirm.kind === 'kick'
              ? `Mời ${confirm.member.displayName} ra khỏi phòng?`
              : `Trao quyền cho ${confirm.member.displayName}?`
          }
          onClose={() => setConfirm(null)}
          footer={
            <>
              <button className="btn btn-quiet" onClick={() => setConfirm(null)}>
                Hủy
              </button>
              <button
                className={`btn ${confirm.kind === 'kick' ? 'btn-danger' : 'btn-primary'}`}
                disabled={actionsDisabled}
                onClick={() => {
                  quizSocket.send({
                    type: confirm.kind === 'kick' ? 'KICK_MEMBER' : 'TRANSFER_HOST',
                    payload: { userId: confirm.member.userId },
                  });
                  setConfirm(null);
                }}
              >
                {confirm.kind === 'kick' ? 'Mời ra' : 'Trao quyền'}
              </button>
            </>
          }
        >
          <p>
            {confirm.kind === 'kick'
              ? 'Người này sẽ không thể vào lại phòng bằng tài khoản hiện tại.'
              : 'Bạn vẫn ở lại phòng như một thành viên.'}
          </p>
        </Modal>
      )}
    </div>
  );
}
