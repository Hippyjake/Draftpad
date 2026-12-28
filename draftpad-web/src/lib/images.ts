import { sanitizeAttachmentFileName } from './syncCodec';

const MAX_DIMENSION = 1280;
const JPEG_QUALITY = 0.72;

/**
 * Compresses an uploaded image via Canvas to match Draftpad Android's
 * Cloud Backup ceiling (JPEG <= 1280px, quality 0.72).
 */
export async function compressImageFile(file: File): Promise<{
  fileName: string;
  mimeType: string;
  bytes: ArrayBuffer;
}> {
  const bitmap = await createImageBitmap(file);
  try {
    const scale = Math.min(1, MAX_DIMENSION / Math.max(bitmap.width, bitmap.height));
    const targetW = Math.max(1, Math.round(bitmap.width * scale));
    const targetH = Math.max(1, Math.round(bitmap.height * scale));
    const canvas = document.createElement('canvas');
    canvas.width = targetW;
    canvas.height = targetH;
    const ctx = canvas.getContext('2d');
    if (!ctx) throw new Error('Canvas 2D context unavailable.');
    ctx.drawImage(bitmap, 0, 0, targetW, targetH);

    const blob = await new Promise<Blob>((resolve, reject) => {
      canvas.toBlob(
        (b) => (b ? resolve(b) : reject(new Error('Could not encode image to JPEG.'))),
        'image/jpeg',
        JPEG_QUALITY
      );
    });
    const bytes = await blob.arrayBuffer();
    const stem = file.name.replace(/\.[^.]+$/, '').replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 40) || 'photo';
    const stamp = Date.now().toString(36);
    const safeName = sanitizeAttachmentFileName(`${stem}_${stamp}.jpg`) ?? `photo_${stamp}.jpg`;
    return { fileName: safeName, mimeType: 'image/jpeg', bytes };
  } finally {
    bitmap.close();
  }
}

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}
