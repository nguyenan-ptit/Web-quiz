import {
  gameApi as mockGameApi,
} from '../mock/api';
import type { Game, GameHistoryItem } from '../types';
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
