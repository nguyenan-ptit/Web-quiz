import { useQueryClient } from '@tanstack/react-query';
import { useAuth } from '../store/auth';
import { quizSocket } from './socket';

export function useClearSession() {
  const queries = useQueryClient();
  return () => {
    quizSocket.disconnect();
    queries.clear();
    localStorage.removeItem('quiz.token');
    useAuth.getState().clear();
  };
}
