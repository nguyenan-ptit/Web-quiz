import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { quizSetApi } from '../lib/quiz-api';
import { QTYPE_LABEL, fmtDateTime } from '../lib/format';
import { notify } from '../store/live';
import { useAuth } from '../store/auth';
import { Empty, ErrorBox, PageHeader, Spinner } from '../components/ui';
import { Icon } from '../components/icons';

/** Trang mở từ liên kết chia sẻ: xem trước bộ đề (không có đáp án) và sao chép về kho. */
export default function SharedQuizSetPage() {
  const code = useParams().code ?? '';
  const me = useAuth((s) => s.user)!;
  const qc = useQueryClient();
  const navigate = useNavigate();
  const { data, error, isLoading } = useQuery({
    queryKey: ['shared-set', code],
    queryFn: () => quizSetApi.getShared(code),
    retry: false,
  });
  const copy = useMutation({
    mutationFn: () => quizSetApi.copyShared(code),
    onSuccess: (s) => {
      qc.invalidateQueries({ queryKey: ['quiz-sets'] });
      notify(`Đã sao chép thành “${s.title}”`, 'success');
      navigate(`/quiz-sets/${s.id}/edit`);
    },
  });

  if (isLoading) return <Spinner />;
  if (error || !data)
    return (
      <div className="page narrow">
        <Empty
          title="Không mở được bộ đề"
          action={
            <Link className="btn" to="/quiz-sets?scope=public">
              Xem thư viện công khai
            </Link>
          }
        >
          {(error as Error | null)?.message ?? 'Mã bộ đề không tồn tại hoặc đã bị tắt chia sẻ.'}
        </Empty>
      </div>
    );

  const { set, mine, questions } = data;
  return (
    <div className="page">
      <PageHeader
        kicker={`Bộ đề được chia sẻ · của ${mine ? 'bạn' : set.ownerName}`}
        title={set.title}
        sub={set.description || 'Không có mô tả.'}
        actions={
          mine ? (
            <Link className="btn btn-primary" to={`/quiz-sets/${set.id}/edit`}>
              Mở trình soạn
            </Link>
          ) : me.isGuest ? (
            <span className="note">
              Khách chỉ xem được. Đăng ký tài khoản để sao chép bộ đề này.
            </span>
          ) : (
            <button
              className="btn btn-primary"
              disabled={copy.isPending}
              onClick={() => copy.mutate()}
            >
              <Icon name="copy" /> {copy.isPending ? 'Đang sao chép…' : 'Sao chép về kho'}
            </button>
          )
        }
      />
      <ErrorBox error={copy.error} />
      <p className="muted small">
        {set.questionCount} câu · {set.playCount} trận đã chơi · cập nhật{' '}
        {fmtDateTime(set.updatedAt)}.{' '}
        {!mine && 'Đáp án được ẩn; sao chép về kho để chỉnh sửa hoặc dùng trong phòng của bạn.'}
      </p>

      {questions.length === 0 ? (
        <Empty title="Bộ đề chưa có câu hỏi" />
      ) : (
        <ol className="shared-questions">
          {questions.map((q) => (
            <li key={q.position}>
              <span className="num muted">{q.position}.</span>
              <span className="q-text">{q.content}</span>
              <span className="muted small">
                {QTYPE_LABEL[q.type]} · {q.choiceCount} lựa chọn
              </span>
            </li>
          ))}
        </ol>
      )}
    </div>
  );
}
