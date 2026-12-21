import { ENDPOINTS } from '../api/endpoints';
import type { DJTrackDto } from '../models/types';
import { DJ_TRACK_MAX_BYTES, validateAudioFile } from '../utilities/validation';
import { apiRequest } from './djangoApi';

export const djTrackService = {
  streamUrl(trackId: string): string {
    return ENDPOINTS.djTrackStream(trackId);
  },

  downloadUrl(trackId: string): string {
    return ENDPOINTS.djTrackDownload(trackId);
  },

  async listTracks(owner: string): Promise<DJTrackDto[]> {
    const res = await apiRequest<{ tracks?: DJTrackDto[] }>(ENDPOINTS.djTracksByOwner(owner), {
      method: 'GET',
      retrySafe: true,
      retries: 1,
    });
    return res.tracks ?? [];
  },

  async uploadTrack(params: {
    file: File;
    title: string;
    genre?: string;
    bpm?: number | null;
    allowDownload: boolean;
    isPublic: boolean;
  }): Promise<DJTrackDto> {
    const check = validateAudioFile(params.file, DJ_TRACK_MAX_BYTES);
    if (!check.valid) throw new Error(check.error);
    if (!params.title.trim()) throw new Error('Track title is required.');

    const form = new FormData();
    form.append('audio', params.file);
    form.append('title', params.title.trim());
    form.append('genre', (params.genre ?? '').trim());
    if (params.bpm && params.bpm > 0) form.append('bpm', String(params.bpm));
    form.append('allow_download', String(params.allowDownload));
    form.append('is_public', String(params.isPublic));

    return apiRequest<DJTrackDto>(ENDPOINTS.djTracks, {
      method: 'POST',
      body: form,
      retrySafe: false,
    });
  },

  async updatePermissions(trackId: string, patch: { allow_download?: boolean; is_public?: boolean }): Promise<DJTrackDto> {
    return apiRequest<DJTrackDto>(ENDPOINTS.djTrackDetail(trackId), {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(patch),
      retrySafe: false,
    });
  },

  async deleteTrack(trackId: string): Promise<void> {
    await apiRequest(ENDPOINTS.djTrackDetail(trackId), {
      method: 'DELETE',
      retrySafe: false,
    });
  },
};
