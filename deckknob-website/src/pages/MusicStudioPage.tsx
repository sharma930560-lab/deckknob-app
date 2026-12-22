import {
  AudioWaveform,
  CheckCircle2,
  Mic,
  Music2,
  RefreshCw,
  Trash2,
  Upload,
  XCircle,
} from 'lucide-react';
import { useCallback, useEffect, useState, type ChangeEvent } from 'react';
import { ChristmasEqualizer, ChristmasPageHeader } from '../components/ChristmasThemeOverlay';
import { useToast } from '../contexts/ToastContext';
import type { MusicStudioJobDto } from '../models/types';
import { friendlyFetchError } from '../services/djangoApi';
import { musicStudioService } from '../services/musicStudioService';
import { formatDuration } from '../utilities/format';
import { validateAudioFile } from '../utilities/validation';

export function MusicStudioPage() {
  const [jobs, setJobs] = useState<MusicStudioJobDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [uploading, setUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState<number>(0);
  const [lastFailedFile, setLastFailedFile] = useState<File | null>(null);
  const [separatingKey, setSeparatingKey] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const { showToast } = useToast();

  const loadJobs = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      setJobs(await musicStudioService.listJobs());
    } catch (e) {
      setError(friendlyFetchError(e, 'Failed to connect to Music Studio server.'));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadJobs();
  }, [loadJobs]);

  const uploadFile = async (file: File) => {
    const check = validateAudioFile(file);
    if (!check.valid) {
      showToast(check.error || 'Invalid audio file.', 'error');
      return;
    }

    setUploading(true);
    setUploadProgress(20);
    setError(null);
    try {
      const progressTimer = window.setInterval(() => {
        setUploadProgress((p) => (p < 85 ? p + 15 : p));
      }, 250);
      const created = await musicStudioService.uploadAudio(file, 'analyze');
      window.clearInterval(progressTimer);
      setUploadProgress(100);
      setLastFailedFile(null);
      setJobs((prev) => [created, ...prev]);
      showToast('Track uploaded to Music Studio.', 'success');
    } catch (err) {
      setLastFailedFile(file);
      setError(friendlyFetchError(err, 'Upload failed.'));
    } finally {
      setUploading(false);
      window.setTimeout(() => setUploadProgress(0), 500);
    }
  };

  const handleFileChange = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file || uploading) return;
    await uploadFile(file);
  };

  const handleExtractStem = async (id: string, mode: 'vocals' | 'instrumental') => {
    const key = `${id}:${mode}`;
    setSeparatingKey(key);
    setError(null);
    try {
      const updated = await musicStudioService.startSeparation(id, mode);
      setJobs((prev) => prev.map((j) => (j.id === id ? updated : j)));
      showToast(
        mode === 'vocals' ? 'Vocals separation started.' : 'Instrumental separation started.',
        'success'
      );
    } catch (err) {
      const msg = friendlyFetchError(err, `Could not start ${mode} separation.`);
      setError(msg);
      showToast(msg, 'error');
    } finally {
      setSeparatingKey(null);
    }
  };

  const handleCancel = async (id: string) => {
    try {
      const updated = await musicStudioService.cancelJob(id);
      setJobs((prev) => prev.map((j) => (j.id === id ? updated : j)));
    } catch (err) {
      showToast(friendlyFetchError(err, 'Could not cancel job.'), 'error');
    }
  };

  const handleRetry = async (id: string) => {
    try {
      const updated = await musicStudioService.retryJob(id);
      setJobs((prev) => prev.map((j) => (j.id === id ? updated : j)));
    } catch (err) {
      showToast(friendlyFetchError(err, 'Could not retry job.'), 'error');
    }
  };

  const handleDelete = async (id: string) => {
    if (!window.confirm('Delete this Music Studio track job?')) return;
    try {
      await musicStudioService.deleteJob(id);
      setJobs((prev) => prev.filter((j) => j.id !== id));
      showToast('Track job deleted.', 'success');
    } catch (err) {
      showToast(friendlyFetchError(err, 'Could not delete job.'), 'error');
    }
  };

  return (
    <div className="mx-auto max-w-3xl space-y-5 px-4 py-5">
      <ChristmasPageHeader
        eyebrow="Christmas DJ Control Room"
        title="Music Studio"
        subtitle="Local Key, BPM & Demucs Stems"
        imageUrl="/assets/christmas-studio-bg.jpg"
        rightSlot={
          <div className="flex items-center gap-2">
            <div className="hidden items-center justify-center rounded-xl border border-[#D8B46A]/30 bg-black/45 px-2.5 py-2 sm:flex">
              <ChristmasEqualizer bars={4} />
            </div>
            <span className="rounded-full border border-[#087653]/50 bg-[#087653]/20 px-3 py-1 text-xs font-bold text-[#6EE7B7]">
              ₹0 Local
            </span>
            <button
              type="button"
              onClick={() => void loadJobs()}
              aria-label="Refresh jobs"
              className="touch-target inline-flex items-center gap-2 rounded-xl border border-[#D8B46A]/30 bg-black/45 px-3.5 py-2 text-xs font-bold text-[#FFF8EE] backdrop-blur-md hover:border-[#DFE104]/60"
            >
              <RefreshCw className={`h-4 w-4 ${loading ? 'animate-spin' : ''}`} />
              Refresh
            </button>
          </div>
        }
      />

      {/* Upload Action */}
      <label
        className={`flex cursor-pointer flex-col items-center justify-center gap-1.5 rounded-2xl bg-[#DFE104] px-5 py-4 text-center text-sm font-extrabold text-[#0A0A0C] transition hover:brightness-105 ${
          uploading ? 'pointer-events-none opacity-75' : ''
        }`}
      >
        <span className="inline-flex items-center gap-2.5">
          <Upload className="h-5 w-5" />
          {uploading
            ? `Uploading audio... ${uploadProgress}%`
            : 'Upload Music (MP3, WAV, M4A, FLAC, OGG)'}
        </span>
        {uploading && (
          <span className="mt-1 h-1.5 w-full max-w-xs overflow-hidden rounded-full bg-[#0A0A0C]/20">
            <span
              className="block h-full rounded-full bg-[#0A0A0C] transition-all"
              style={{ width: `${uploadProgress}%` }}
            />
          </span>
        )}
        <input
          type="file"
          accept=".mp3,.wav,.m4a,.aac,.flac,.ogg,audio/*"
          className="sr-only"
          onChange={(e) => void handleFileChange(e)}
        />
      </label>

      {error && (
        <div
          role="alert"
          className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-[#FF453A]/40 bg-[#2A1111] px-4 py-3 text-sm text-[#FFD2CE]"
        >
          <span className="min-w-0 flex-1">{error}</span>
          <div className="flex items-center gap-2">
            {lastFailedFile && (
              <button
                type="button"
                onClick={() => void uploadFile(lastFailedFile)}
                className="rounded-lg border border-[#DFE104]/50 px-3 py-1.5 text-xs font-bold text-[#DFE104]"
              >
                Retry Upload
              </button>
            )}
            <button
              type="button"
              onClick={() => void loadJobs()}
              className="rounded-lg bg-[#DFE104] px-3 py-1.5 text-xs font-bold text-[#0A0A0C]"
            >
              Retry
            </button>
          </div>
        </div>
      )}

      {jobs.length === 0 && !loading ? (
        <div className="rounded-2xl border border-[#24242D] bg-[#141418] p-10 text-center">
          <AudioWaveform className="mx-auto mb-3 h-10 w-10 text-[#DFE104]" />
          <p className="text-lg font-bold text-[#F0F0F5]">No Tracks Analyzed Yet</p>
          <p className="mx-auto mt-1.5 max-w-md text-sm text-[#8E8E9F]">
            Upload an MP3, WAV, M4A, FLAC, or OGG file to detect its musical key, scale, BPM, and
            separate Vocals or Instrumental locally.
          </p>
        </div>
      ) : (
        <div className="space-y-3">
          {jobs.map((job) => {
            const vocalsBusy = separatingKey === `${job.id}:vocals`;
            const instBusy = separatingKey === `${job.id}:instrumental`;
            const isActive = job.status === 'queued' || job.status === 'processing';
            return (
              <div key={job.id} className="rounded-2xl border border-[#24242D] bg-[#141418] p-4">
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div className="min-w-0">
                    <p className="truncate font-bold text-[#F0F0F5]">{job.original_filename}</p>
                    <p className="mt-0.5 text-xs text-[#8E8E9F]">
                      Status: <span className="font-semibold text-[#DFE104]">{job.status}</span> ·{' '}
                      {formatDuration(job.duration_seconds)}
                    </p>
                  </div>
                  <div className="flex items-center gap-1.5">
                    {isActive && (
                      <button
                        type="button"
                        onClick={() => void handleCancel(job.id)}
                        className="rounded-lg border border-[#24242D] p-2 text-[#8E8E9F] hover:text-[#FF453A]"
                        aria-label="Cancel job"
                      >
                        <XCircle className="h-4 w-4" />
                      </button>
                    )}
                    {(job.status === 'failed' || job.status === 'cancelled') && (
                      <button
                        type="button"
                        onClick={() => void handleRetry(job.id)}
                        className="rounded-lg border border-[#24242D] p-2 text-[#8E8E9F] hover:text-[#DFE104]"
                        aria-label="Retry job"
                      >
                        <RefreshCw className="h-4 w-4" />
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => void handleDelete(job.id)}
                      className="rounded-lg border border-[#24242D] p-2 text-[#8E8E9F] hover:text-[#FF453A]"
                      aria-label="Delete job"
                    >
                      <Trash2 className="h-4 w-4" />
                    </button>
                  </div>
                </div>

                {isActive && (
                  <div className="mt-3 h-1.5 w-full overflow-hidden rounded-full bg-[#24242D]">
                    <div
                      className="h-full rounded-full bg-[#DFE104] transition-all"
                      style={{ width: `${Math.max(8, Math.min(100, job.progress || 10))}%` }}
                    />
                  </div>
                )}

                {(job.detected_key || job.detected_bpm) && (
                  <div className="mt-3 flex flex-wrap gap-2 text-xs font-bold">
                    {job.detected_key && (
                      <span className="rounded-lg bg-[#DFE104]/15 px-2.5 py-1 text-[#DFE104]">
                        Key: {job.detected_key} {job.detected_scale ?? ''}
                      </span>
                    )}
                    {job.detected_bpm && (
                      <span className="rounded-lg bg-[#00F0FF]/15 px-2.5 py-1 text-[#00F0FF]">
                        {Math.round(job.detected_bpm)} BPM
                      </span>
                    )}
                  </div>
                )}

                {/* Stem Separation Controls */}
                <div className="mt-3 flex flex-wrap gap-2">
                  <button
                    type="button"
                    disabled={isActive || vocalsBusy}
                    onClick={() => void handleExtractStem(job.id, 'vocals')}
                    className="inline-flex items-center gap-1.5 rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3 py-2 text-xs font-bold text-[#F0F0F5] hover:border-[#DFE104]/60 disabled:opacity-40"
                  >
                    {job.vocals_ready ? (
                      <CheckCircle2 className="h-3.5 w-3.5 text-[#00D68F]" />
                    ) : (
                      <Mic className="h-3.5 w-3.5 text-[#DFE104]" />
                    )}
                    {vocalsBusy
                      ? 'Starting...'
                      : job.vocals_ready
                      ? 'Vocals Ready'
                      : 'Extract Vocals'}
                  </button>

                  <button
                    type="button"
                    disabled={isActive || instBusy}
                    onClick={() => void handleExtractStem(job.id, 'instrumental')}
                    className="inline-flex items-center gap-1.5 rounded-xl border border-[#24242D] bg-[#0A0A0C] px-3 py-2 text-xs font-bold text-[#F0F0F5] hover:border-[#00F0FF]/60 disabled:opacity-40"
                  >
                    {job.instrumental_ready ? (
                      <CheckCircle2 className="h-3.5 w-3.5 text-[#00D68F]" />
                    ) : (
                      <Music2 className="h-3.5 w-3.5 text-[#00F0FF]" />
                    )}
                    {instBusy
                      ? 'Starting...'
                      : job.instrumental_ready
                      ? 'Instrumental Ready'
                      : 'Extract Instrumental'}
                  </button>
                </div>

                {job.error_message && (
                  <p className="mt-2 text-xs text-[#FF8A80]">{job.error_message}</p>
                )}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}

export default MusicStudioPage;
