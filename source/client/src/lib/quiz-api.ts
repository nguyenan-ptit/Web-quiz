import { quizSetApi as mockQuizSetApi, type QuestionInput } from '../mock/api';
import type {
  Question,
  QuestionStat,
  QuizSet,
  QuizSetSummary,
  SharedQuizSet,
  Visibility,
} from '../types';
import { apiFetch } from './http';
import { mockEnabled } from './runtime';

export type { QuestionInput };

/** BR09: 2–6 lựa chọn; SINGLE/TRUE_FALSE đúng 1 đáp án; MULTIPLE ít nhất 1; points 10..1000. */
export function validateQuestion(q: QuestionInput): string | null {
  if (!q.content.trim()) return 'Nội dung câu hỏi không được trống';
  if (q.choices.length < 2 || q.choices.length > 6) return 'Mỗi câu có 2 đến 6 lựa chọn';
  if (q.choices.some((c) => !c.content.trim())) return 'Lựa chọn không được để trống';
  const correct = q.choices.filter((c) => c.isCorrect).length;
  if (q.type === 'TRUE_FALSE' && q.choices.length !== 2) return 'Câu đúng/sai có đúng 2 lựa chọn';
  if ((q.type === 'SINGLE' || q.type === 'TRUE_FALSE') && correct !== 1)
    return 'Câu này phải có đúng 1 đáp án đúng';
  if (q.type === 'MULTIPLE' && correct < 1) return 'Câu nhiều đáp án cần ít nhất 1 đáp án đúng';
  if (q.timeLimitMs != null && (q.timeLimitMs < 5000 || q.timeLimitMs > 300000))
    return 'Thời gian mỗi câu từ 5 đến 300 giây';
  if (q.points < 10 || q.points > 1000) return 'Điểm tối đa từ 10 đến 1000';
  return null;
}

/** Lấy mã bộ đề từ chuỗi người dùng dán vào: mã trần hoặc cả liên kết …/shared/MÃ. */
export function parseShareCode(input: string): string | null {
  const last = input.trim().replace(/\/+$/, '').split('/').pop() ?? '';
  const code = last.toUpperCase();
  return /^[A-HJ-NP-Z2-9]{8}$/.test(code) ? code : null;
}

export const quizSetApi: typeof mockQuizSetApi = mockEnabled
  ? mockQuizSetApi
  : {
      list: (scope: 'mine' | 'public') =>
        apiFetch<QuizSetSummary[]>(`/api/quiz-sets?scope=${encodeURIComponent(scope)}`),

      selectable: () => apiFetch<QuizSetSummary[]>('/api/quiz-sets?scope=selectable'),

      get: (id: number) => apiFetch<QuizSet>(`/api/quiz-sets/${id}/questions`),

      create: (input: { title: string; description: string; visibility: Visibility }) =>
        apiFetch<QuizSet>('/api/quiz-sets', { method: 'POST', body: input }),

      update: (id: number, input: { title: string; description: string; visibility: Visibility }) =>
        apiFetch<QuizSet>(`/api/quiz-sets/${id}`, { method: 'PUT', body: input }),

      remove: async (id: number) => {
        await apiFetch(`/api/quiz-sets/${id}`, { method: 'DELETE' });
        return true;
      },

      copy: (id: number) =>
        apiFetch<QuizSetSummary>(`/api/quiz-sets/${id}/copy`, { method: 'POST' }),

      enableShare: (id: number) =>
        apiFetch<{ shareCode: string }>(`/api/quiz-sets/${id}/share`, { method: 'POST' }),

      disableShare: async (id: number) => {
        await apiFetch(`/api/quiz-sets/${id}/share`, { method: 'DELETE' });
        return true;
      },

      getShared: (code: string) =>
        apiFetch<SharedQuizSet>(`/api/shared/${encodeURIComponent(code)}`),

      copyShared: (code: string) =>
        apiFetch<QuizSetSummary>(`/api/shared/${encodeURIComponent(code)}/copy`, {
          method: 'POST',
        }),

      addQuestion: (setId: number, input: QuestionInput) =>
        apiFetch<Question>(`/api/quiz-sets/${setId}/questions`, { method: 'POST', body: input }),

      updateQuestion: (_setId: number, questionId: number, input: QuestionInput) =>
        apiFetch<Question>(`/api/questions/${questionId}`, { method: 'PUT', body: input }),

      deleteQuestion: async (_setId: number, questionId: number) => {
        await apiFetch(`/api/questions/${questionId}`, { method: 'DELETE' });
        return true;
      },

      moveQuestion: (_setId: number, questionId: number, dir: -1 | 1) =>
        apiFetch<QuizSet>(`/api/questions/${questionId}/move`, { method: 'PATCH', body: { dir } }),

      importCsv: (setId: number, csv: string) =>
        apiFetch<{ added: number; errors: string[]; retryCsv: string }>(
          `/api/quiz-sets/${setId}/import`,
          {
            method: 'POST',
            body: { csv },
          },
        ),

      stats: (id: number) =>
        apiFetch<{
          set: QuizSetSummary;
          gameCount: number;
          playerCount: number;
          avgScore: number;
          questions: QuestionStat[];
        }>(`/api/quiz-sets/${id}/stats`),
    };
