import { describe, expect, it } from 'vitest';
import { extractHashtags, extractMentions, formatCount, formatDuration } from '../src/utilities/format';
import { isEventExpired, validateAudioFile, validateEmail } from '../src/utilities/validation';

describe('utilities/format', () => {
  it('formats large counts compactly', () => {
    expect(formatCount(0)).toBe('0');
    expect(formatCount(950)).toBe('950');
    expect(formatCount(1500)).toBe('1.5K');
    expect(formatCount(2_000_000)).toBe('2M');
  });

  it('formats durations as m:ss', () => {
    expect(formatDuration(0)).toBe('0:00');
    expect(formatDuration(65)).toBe('1:05');
    expect(formatDuration(185)).toBe('3:05');
  });

  it('extracts unique hashtags and mentions', () => {
    expect(extractHashtags('Live #Techno #afrohouse #techno')).toEqual(['techno', 'afrohouse']);
    expect(extractMentions('With @dj.one and @dj_two @dj.one')).toEqual(['dj.one', 'dj_two']);
  });
});

describe('utilities/validation', () => {
  it('validates supported audio formats and size limits', () => {
    expect(validateAudioFile({ name: 'set.mp3', size: 1024 }).valid).toBe(true);
    expect(validateAudioFile({ name: 'set.flac', size: 1024 }).valid).toBe(true);
    expect(validateAudioFile({ name: 'malware.exe', size: 1024 }).valid).toBe(false);
    expect(validateAudioFile({ name: 'empty.wav', size: 0 }).valid).toBe(false);
    expect(validateAudioFile({ name: 'huge.mp3', size: 60 * 1024 * 1024 }).valid).toBe(false);
  });

  it('validates email addresses', () => {
    expect(validateEmail('dj@deckknob.app')).toBe(true);
    expect(validateEmail('invalid-email')).toBe(false);
  });

  it('detects expired events accurately', () => {
    const past = Date.now() - 24 * 60 * 60 * 1000;
    const future = Date.now() + 24 * 60 * 60 * 1000;
    expect(isEventExpired(past, past - 3600_000)).toBe(true);
    expect(isEventExpired(future, Date.now())).toBe(false);
  });
});
