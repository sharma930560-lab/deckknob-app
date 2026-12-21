import { ENDPOINTS } from '../api/endpoints';
import type { MusicStudioJobDto } from '../models/types';
import { validateAudioFile, MUSIC_STUDIO_MAX_BYTES } from '../utilities/validation';
import { apiRequest } from './djangoApi';

export const musicStudioService = {
  async listJobs(): Promise<MusicStudioJobDto[]> {
    const res = await apiRequest<{ jobs?: MusicStudioJobDto[] } | MusicStudioJobDto[]>(
      ENDPOINTS.musicStudioJobs,
      { method: 'GET', retrySafe: true, retries: 1 }
    );
    if (Array.isArray(res)) return res;
    return res.jobs ?? [];
  },

  async getJob(jobId: string): Promise<MusicStudioJobDto> {
    return apiRequest<MusicStudioJobDto>(ENDPOINTS.musicStudioJob(jobId), {
      method: 'GET',
      retrySafe: true,
      retries: 1,
    });
  },

  async uploadAudio(file: File, actionMode: 'analyze' | 'vocals' | 'instrumental' = 'analyze'): Promise<MusicStudioJobDto> {
    const check = validateAudioFile(file, MUSIC_STUDIO_MAX_BYTES);
    if (!check.valid) throw new Error(check.error);
    const form = new FormData();
    form.append('audio', file);
    form.append('action_mode', actionMode);
    return apiRequest<MusicStudioJobDto>(ENDPOINTS.musicStudioJobs, {
      method: 'POST',
      body: form,
      retrySafe: false,
    });
  },

  async startSeparation(jobId: string, mode: 'vocals' | 'instrumental'): Promise<MusicStudioJobDto> {
    return apiRequest<MusicStudioJobDto>(ENDPOINTS.musicStudioSeparate(jobId), {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ mode }),
      retrySafe: false,
    });
  },

  async cancelJob(jobId: string): Promise<MusicStudioJobDto> {
    return apiRequest<MusicStudioJobDto>(ENDPOINTS.musicStudioCancel(jobId), {
      method: 'POST',
      retrySafe: false,
    });
  },

  async retryJob(jobId: string): Promise<MusicStudioJobDto> {
    return apiRequest<MusicStudioJobDto>(ENDPOINTS.musicStudioRetry(jobId), {
      method: 'POST',
      retrySafe: false,
    });
  },

  async deleteJob(jobId: string): Promise<void> {
    await apiRequest(ENDPOINTS.musicStudioJob(jobId), {
      method: 'DELETE',
      retrySafe: false,
    });
  },
};
