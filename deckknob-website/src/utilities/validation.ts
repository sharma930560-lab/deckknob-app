export const SUPPORTED_AUDIO_EXTENSIONS = new Set(['mp3', 'wav', 'm4a', 'aac', 'flac', 'ogg']);
export const MUSIC_STUDIO_MAX_BYTES = 50 * 1024 * 1024; // 50 MB (matches Django + Android)
export const DJ_TRACK_MAX_BYTES = 25 * 1024 * 1024; // 25 MB (matches Android DJTrackRepository)

export function validateAudioFile(
  file: Pick<File, 'name' | 'size'>,
  maxBytes = MUSIC_STUDIO_MAX_BYTES
): { valid: boolean; error?: string } {
  const ext = file.name.split('.').pop()?.toLowerCase() ?? '';
  if (!ext || !SUPPORTED_AUDIO_EXTENSIONS.has(ext)) {
    return {
      valid: false,
      error: `Unsupported audio format '.${ext || 'unknown'}'. Supported: MP3, WAV, M4A, AAC, FLAC, OGG.`,
    };
  }
  if (file.size <= 0) {
    return { valid: false, error: 'Selected audio file is empty.' };
  }
  if (file.size > maxBytes) {
    const mb = Math.round(maxBytes / (1024 * 1024));
    return { valid: false, error: `File exceeds the ${mb} MB upload limit.` };
  }
  return { valid: true };
}

export function validateEmail(email: string): boolean {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim());
}

export function isEventExpired(endsAtMs: number | undefined, startsAtMs: number): boolean {
  const cutoff = endsAtMs && endsAtMs > startsAtMs ? endsAtMs : startsAtMs + 6 * 60 * 60 * 1000;
  return Date.now() > cutoff;
}
