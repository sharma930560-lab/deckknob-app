const defaultApiOrigin = import.meta.env.PROD
  ? 'https://deckknob-backend.onrender.com'
  : 'http://localhost:8000';
const rawApiOrigin = (import.meta.env.VITE_API_URL as string | undefined) || defaultApiOrigin;
export const API_ORIGIN = rawApiOrigin.replace(/\/$/, '');
export const API_BASE = API_ORIGIN.endsWith('/api') ? API_ORIGIN : `${API_ORIGIN}/api`;

export const ENDPOINTS = {
  health: `${API_BASE}/health/`,
  login: `${API_BASE}/token/`,
  register: `${API_BASE}/users/register/`,
  checkUsername: (username: string) =>
    `${API_BASE}/auth/check-username/?username=${encodeURIComponent(username)}`,

  // DJ Tracks (shared private streaming proxy & download authorization)
  djTracks: `${API_BASE}/users/dj-tracks/`,
  djTracksByOwner: (owner: string) =>
    `${API_BASE}/users/dj-tracks/?owner=${encodeURIComponent(owner)}`,
  djTrackDetail: (id: string) => `${API_BASE}/users/dj-tracks/${encodeURIComponent(id)}/`,
  djTrackStream: (id: string) => `${API_BASE}/users/dj-tracks/${encodeURIComponent(id)}/stream/`,
  djTrackDownload: (id: string) => `${API_BASE}/users/dj-tracks/${encodeURIComponent(id)}/download/`,

  // Music Studio (shared Django REST + optional Demucs worker)
  musicStudioJobs: `${API_BASE}/music-studio/jobs/`,
  musicStudioJob: (id: string) => `${API_BASE}/music-studio/jobs/${encodeURIComponent(id)}/`,
  musicStudioSeparate: (id: string) =>
    `${API_BASE}/music-studio/jobs/${encodeURIComponent(id)}/separate/`,
  musicStudioCancel: (id: string) =>
    `${API_BASE}/music-studio/jobs/${encodeURIComponent(id)}/cancel/`,
  musicStudioRetry: (id: string) =>
    `${API_BASE}/music-studio/jobs/${encodeURIComponent(id)}/retry/`,
} as const;
