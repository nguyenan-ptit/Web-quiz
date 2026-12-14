import { useState } from 'react';
import { quizSocket } from '../lib/socket';
import { Icon } from './icons';

export function StartGameControl({ disabled, hasOtherPlayer }: { disabled: boolean; hasOtherPlayer: boolean }) {
  const [hostPlays, setHostPlays] = useState(false);
  return (
    <div className="form start-control">
      <label className="field">
        <span className="field-label">Vai trò của bạn trong trận</span>
        <select value={hostPlays ? 'play' : 'watch'} onChange={e => setHostPlays(e.target.value === 'play')}>
          <option value="watch">Chỉ theo dõi bảng xếp hạng</option>
          <option value="play">Tham gia trả lời câu hỏi</option>
        </select>
      </label>
      {!hasOtherPlayer && !hostPlays && <p className="field-hint">Mời thêm người chơi hoặc chọn tham gia để bắt đầu.</p>}
      <button type="button" className="btn btn-primary btn-lg btn-block" disabled={disabled || (!hasOtherPlayer && !hostPlays)}
        onClick={() => quizSocket.send({ type: 'START_GAME', payload: { hostPlays } })}>
        Bắt đầu trận <Icon name="arrowRight" />
      </button>
    </div>
  );
}
