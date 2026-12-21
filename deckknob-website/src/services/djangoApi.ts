import { ENDPOINTS } from '../api/endpoints';
import { auth } from './firebase';

export class ApiError extends Error {
  status: number;
  constructor(message: string, status: number) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
  }
}

const TOKEN_STORAGE_KEY = 'dk_jwt_access';

export function getStoredAccessToken(): string | null {
  try {
    return localStorage.getItem(TOKEN_STORAGE_KEY);
  } catch {
    return null;
  }
}

export function setStoredAccessToken(token: string | null): void {
  try {
    if (token) localStorage.setItem(TOKEN_STORAGE_KEY, token);
    else localStorage.removeItem(TOKEN_STORAGE_KEY);
  } catch {
    // Ignore storage quota/privacy mode failures
  }
}

export function friendlyFetchError(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    if (error.status === 401) return 'Authentication required. Please sign in again.';
    if (error.status === 403) return 'You do not have permission to perform this action.';
    if (error.status === 503) {
      return error.message || 'This processing service is temporarily unavailable on the server.';
    }
    return error.message || fallback;
  }
  if (error instanceof TypeError) {
    return 'Unable to reach DECKKNOB server. Check your connection or backend status.';
  }
  if (error instanceof Error && error.message) return error.message;
  return fallback;
}

export async function apiRequest<T>(
  url: string,
  options: RequestInit & { retrySafe?: boolean; retries?: number } = {}
): Promise<T> {
  const { retrySafe = false, retries = 1, headers: rawHeaders, ...rest } = options;
  const headers = new Headers(rawHeaders);
  const token = getStoredAccessToken();
  if (token && !headers.has('Authorization')) {
    headers.set('Authorization', `Bearer ${token}`);
  } else if (!headers.has('Authorization') && !headers.has('X-Firebase-Auth') && auth?.currentUser) {
    try {
      const idToken = await auth.currentUser.getIdToken();
      if (idToken) {
        headers.set('X-Firebase-Auth', idToken);
      }
    } catch {
      // Let server return 401 honestly if Firebase ID token cannot be retrieved
    }
  }

  let attempt = 0;
  // Retry only explicitly safe/idempotent requests on network errors or Render Free cold-start 502/503/504
  while (true) {
    try {
      const controller = new AbortController();
      const timeoutId = window.setTimeout(() => controller.abort(), 75000);
      const response = await fetch(url, { ...rest, headers, signal: rest.signal ?? controller.signal });
      window.clearTimeout(timeoutId);
      const contentType = response.headers.get('content-type') || '';
      if (!response.ok) {
        if (retrySafe && attempt < Math.max(retries, 2) && [502, 503, 504].includes(response.status)) {
          attempt += 1;
          await new Promise((r) => window.setTimeout(r, 2500));
          continue;
        }
        let message = `Request failed (${response.status})`;
        if (contentType.includes('application/json')) {
          try {
            const payload = (await response.json()) as { detail?: string; error?: string };
            message = payload.error || payload.detail || message;
          } catch {
            // keep default status message
          }
        }
        throw new ApiError(message, response.status);
      }
      if (response.status === 204) return undefined as T;
      if (contentType.includes('application/json')) {
        return (await response.json()) as T;
      }
      return (await response.text()) as unknown as T;
    } catch (err) {
      const canRetry = retrySafe && attempt < retries && !(err instanceof ApiError);
      if (!canRetry) throw err;
      attempt += 1;
      await new Promise((r) => setTimeout(r, 400 * attempt));
    }
  }
}

export async function checkBackendHealth(): Promise<{ status: string; database: string }> {
  return apiRequest<{ status: string; database: string }>(ENDPOINTS.health, {
    method: 'GET',
    retrySafe: true,
    retries: 1,
  });
}
