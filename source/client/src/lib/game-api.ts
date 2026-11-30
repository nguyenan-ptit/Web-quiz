import {
  gameApi as mockGameApi,
  statsApi as mockStatsApi,
} from '../mock/api';
import type { Game, GameHistoryItem, GlobalLeaderboardEntry } from '../types';
import { apiFetch } from './http';
import { mockEnabled } from './runtime';

export const gameApi: typeof mockGameApi = mockEnabled
  ? mockGameApi
  : {
      list: (role: 'player' | 'host') =>
        apiFetch<GameHistoryItem[]>(`/api/games?role=${encodeURIComponent(role)}`),

      get: (id: string) =>
        apiFetch<Game>(`/api/games/${encodeURIComponent(id)}`),
    };

export const statsApi: typeof mockStatsApi = mockEnabled
  ? mockStatsApi
  : {
      leaderboard: () =>
        apiFetch<GlobalLeaderboardEntry[]>('/api/leaderboard'),
    };
