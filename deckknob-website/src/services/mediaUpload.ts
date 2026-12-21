const CLOUDINARY_CLOUD_NAME = 'mmdsfe3u';
const CLOUDINARY_UPLOAD_PRESET = 'deckknob_uploads';
const CLOUDINARY_UPLOAD_URL = `https://api.cloudinary.com/v1_1/${CLOUDINARY_CLOUD_NAME}/auto/upload`;

export async function uploadMediaToCloudinary(
  file: File,
  folder: 'posts' | 'reels' | 'stories' = 'posts'
): Promise<string> {
  const maxBytes = file.type.startsWith('video/') ? 50 * 1024 * 1024 : 15 * 1024 * 1024;
  if (file.size <= 0 || file.size > maxBytes) {
    throw new Error(
      file.type.startsWith('video/')
        ? 'Video must be under 50 MB.'
        : 'Image must be under 15 MB.'
    );
  }

  const form = new FormData();
  form.append('file', file);
  form.append('upload_preset', CLOUDINARY_UPLOAD_PRESET);
  form.append('folder', `deckknob/${folder}`);

  const response = await fetch(CLOUDINARY_UPLOAD_URL, {
    method: 'POST',
    body: form,
  });

  if (!response.ok) {
    throw new Error(`Media upload failed (HTTP ${response.status}).`);
  }

  const data = (await response.json()) as { secure_url?: string };
  if (!data.secure_url) {
    throw new Error('Upload succeeded but returned no media URL.');
  }
  return data.secure_url;
}
