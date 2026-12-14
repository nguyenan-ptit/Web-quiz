import { useEffect, useRef, useState, type FormEvent } from 'react';
import { fmtTime } from '../lib/format';
import type { ChatMessage } from '../types';

export const CHAT_MAX = 300;
/** Đếm theo ký tự (code point) như server, để một emoji không bị tính thành hai. */
const chars = (s: string) => Array.from(s).length;

/**
 * Khung chat phòng chờ, dùng chung cho phòng giả lập và phòng thật.
 * Nội dung luôn hiển thị dạng chữ (CH7). Ô nhập chỉ được xóa sau khi gửi thành công.
 */
export function Chat({
  messages,
  meId,
  disabled,
  disabledHint = 'Chat tạm khóa khi đang chơi',
  busy = false,
  onSend,
}: {
  messages: ChatMessage[];
  meId: number;
  disabled: boolean;
  disabledHint?: string;
  busy?: boolean;
  onSend: (content: string) => Promise<boolean>;
}) {
  const [text, setText] = useState('');
  const [sending, setSending] = useState(false);
  const listRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  useEffect(() => {
    listRef.current?.scrollTo({ top: listRef.current.scrollHeight });
  }, [messages.length]);

  const trimmed = text.trim();
  const locked = disabled || sending || busy;
  const send = async (e: FormEvent) => {
    e.preventDefault();
    if (locked || !trimmed) return;
    setSending(true);
    const ok = await onSend(trimmed);
    setSending(false);
    if (ok) setText('');
    inputRef.current?.focus();
  };

  return (
    <div className="chat">
      <div
        className="chat-list"
        ref={listRef}
        role="log"
        aria-live="polite"
        aria-label="Tin nhắn trong phòng"
      >
        {messages.length === 0 && (
          <div className="muted small chat-empty">Chưa có tin nhắn. Chào cả phòng một câu nhé!</div>
        )}
        {messages.map((m, i) => {
          if (m.userId === 0)
            return (
              <div key={m.id} className="chat-system">
                {m.content}
              </div>
            );
          const grouped = i > 0 && messages[i - 1].userId === m.userId;
          return (
            <div
              key={m.id}
              className={`chat-msg ${m.userId === meId ? 'mine' : ''} ${grouped ? 'grouped' : ''}`}
            >
              {!grouped && (
                <div className="chat-meta">
                  <span className="chat-author">{m.userId === meId ? 'Bạn' : m.displayName}</span>
                  <time className="chat-time" dateTime={m.sentAt}>
                    {fmtTime(m.sentAt)}
                  </time>
                </div>
              )}
              <div className="chat-text">{m.content}</div>
            </div>
          );
        })}
      </div>
      <form className="chat-form" onSubmit={send}>
        <label className="sr-only" htmlFor="chat-input">
          Tin nhắn
        </label>
        <input
          id="chat-input"
          ref={inputRef}
          name="chat"
          value={text}
          onChange={(e) => setText(Array.from(e.target.value).slice(0, CHAT_MAX).join(''))}
          placeholder={disabled ? disabledHint : 'Nhắn cho cả phòng…'}
          disabled={disabled}
          autoComplete="off"
          enterKeyHint="send"
        />
        <button className="btn btn-primary" disabled={locked || !trimmed}>
          {sending ? 'Đang gửi…' : 'Gửi'}
        </button>
      </form>
      <div className="chat-count num" aria-hidden="true">
        {chars(text)}/{CHAT_MAX}
      </div>
    </div>
  );
}
