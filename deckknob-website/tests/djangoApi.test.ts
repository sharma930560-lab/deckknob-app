import { describe, expect, it, vi } from 'vitest';
import { ApiError, apiRequest, friendlyFetchError } from '../src/services/djangoApi';

describe('services/djangoApi', () => {
  it('maps HTTP errors to user-friendly messages', () => {
    expect(friendlyFetchError(new ApiError('Unauthorized', 401), 'fallback')).toContain('Authentication required');
    expect(friendlyFetchError(new ApiError('Forbidden', 403), 'fallback')).toContain('permission');
    expect(friendlyFetchError(new ApiError('ML worker offline', 503), 'fallback')).toBe('ML worker offline');
    expect(friendlyFetchError(new TypeError('Failed to fetch'), 'fallback')).toContain('Unable to reach');
  });

  it('retries safe GET requests on transient network failure', async () => {
    const fetchMock = vi
      .fn()
      .mockRejectedValueOnce(new TypeError('Network drop'))
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ status: 'ok', database: 'ok' }), {
          status: 200,
          headers: { 'content-type': 'application/json' },
        })
      );
    vi.stubGlobal('fetch', fetchMock);

    const res = await apiRequest<{ status: string }>('http://localhost:8000/api/health/', {
      retrySafe: true,
      retries: 1,
    });
    expect(res.status).toBe('ok');
    expect(fetchMock).toHaveBeenCalledTimes(2);
    vi.unstubAllGlobals();
  });

  it('does not retry non-idempotent POST requests', async () => {
    const fetchMock = vi.fn().mockRejectedValue(new TypeError('Network drop'));
    vi.stubGlobal('fetch', fetchMock);

    await expect(
      apiRequest('http://localhost:8000/api/music-studio/jobs/', { method: 'POST', retrySafe: false })
    ).rejects.toThrow();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    vi.unstubAllGlobals();
  });
});
