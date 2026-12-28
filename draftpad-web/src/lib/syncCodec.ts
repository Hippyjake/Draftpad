import type { MergeAction } from './types';

export const RAW_CHUNK_SIZE_BYTES = 262_144; // 256 KiB -> ~349 KB base64
export const MAX_BASE64_CHUNK_LENGTH = 520_000;
export const MAX_CHUNK_COUNT = 50;
export const MAX_TOTAL_BYTES = 15_000_000;

const SAFE_ID_REGEX = /^[a-zA-Z0-9_-]{1,128}$/;
const CONFLICT_PATTERN = /^(.*)\.sync-conflict-\d{8}-\d{6}(?:-[A-Za-z0-9]+)?(\.[^.]+)?$/;
const encoder = new TextEncoder();

export async function sha256HexBytes(bytes: Uint8Array): Promise<string> {
  const copy = new Uint8Array(bytes.byteLength);
  copy.set(bytes);
  const digest = await crypto.subtle.digest('SHA-256', copy.buffer);
  const view = new Uint8Array(digest);
  let out = '';
  for (let i = 0; i < view.length; i++) {
    out += view[i].toString(16).padStart(2, '0');
  }
  return out;
}

export async function sha256HexText(text: string): Promise<string> {
  return sha256HexBytes(encoder.encode(text));
}

/** Exact byte-for-byte match with Android SyncHashUtil.noteHash */
export async function noteHash(
  title: string,
  collection: string,
  content: string,
  isPinned: boolean
): Promise<string> {
  return sha256HexText(`${title}\u0000${collection}\u0000${isPinned}\u0000${content}`);
}

/** Exact byte-for-byte match with Android SyncHashUtil.templateHash */
export async function templateHash(
  name: string,
  description: string,
  defaultTitle: string,
  collection: string,
  content: string
): Promise<string> {
  return sha256HexText(
    `${name}\u0000${description}\u0000${defaultTitle}\u0000${collection}\u0000${content}`
  );
}

/** Exact match with Android SyncHashUtil.firestoreFileKey */
export async function firestoreFileKey(fileName: string): Promise<string> {
  return (await sha256HexText(fileName.trim())).slice(0, 32);
}

export function isSafeFirestoreId(value: string): boolean {
  return SAFE_ID_REGEX.test(value);
}

export function generateSyncId(prefix = 'dp'): string {
  const raw =
    typeof crypto.randomUUID === 'function'
      ? crypto.randomUUID().replace(/-/g, '')
      : `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 14)}`;
  return `${prefix}_${raw.slice(0, 24)}`;
}

export function threeWayMerge(
  localHash: string,
  remoteHash: string,
  baseHash: string | null | undefined
): MergeAction {
  if (localHash === remoteHash) return 'no_op';
  if (!baseHash) return 'conflict_keep_both';
  const localChanged = localHash !== baseHash;
  const remoteChanged = remoteHash !== baseHash;
  if (localChanged && !remoteChanged) return 'push_local';
  if (!localChanged && remoteChanged) return 'pull_remote';
  return 'conflict_keep_both';
}

function bytesToBase64(bytes: Uint8Array): string {
  let binary = '';
  const step = 0x8000;
  for (let i = 0; i < bytes.length; i += step) {
    const slice = bytes.subarray(i, i + step);
    binary += String.fromCharCode(...slice);
  }
  return btoa(binary);
}

function base64ToBytes(base64: string): Uint8Array | null {
  try {
    const binary = atob(base64);
    const out = new Uint8Array(binary.length);
    for (let i = 0; i < binary.length; i++) {
      out[i] = binary.charCodeAt(i);
    }
    return out;
  } catch {
    return null;
  }
}

export function splitToBase64Chunks(
  bytes: Uint8Array,
  chunkSize = RAW_CHUNK_SIZE_BYTES
): string[] {
  if (chunkSize <= 0) throw new Error('Chunk size must be positive.');
  if (bytes.byteLength > MAX_TOTAL_BYTES) {
    throw new Error('Attachment exceeds maximum cloud sync size (15 MB).');
  }
  if (bytes.byteLength === 0) return [];
  const chunks: string[] = [];
  for (let offset = 0; offset < bytes.byteLength; offset += chunkSize) {
    const end = Math.min(offset + chunkSize, bytes.byteLength);
    const encoded = bytesToBase64(bytes.subarray(offset, end));
    if (encoded.length > MAX_BASE64_CHUNK_LENGTH) {
      throw new Error('Encoded chunk exceeds Firestore size guard.');
    }
    chunks.push(encoded);
  }
  if (chunks.length > MAX_CHUNK_COUNT) {
    throw new Error('Attachment requires too many Firestore chunks.');
  }
  return chunks;
}

export async function reassembleFromBase64Chunks(
  orderedChunks: string[],
  expectedSha256: string
): Promise<Uint8Array | null> {
  if (orderedChunks.length === 0) return null;
  const parts: Uint8Array[] = [];
  let total = 0;
  for (const chunk of orderedChunks) {
    const decoded = base64ToBytes(chunk);
    if (!decoded) return null;
    total += decoded.byteLength;
    if (total > MAX_TOTAL_BYTES) return null;
    parts.push(decoded);
  }
  const combined = new Uint8Array(total);
  let pos = 0;
  for (const part of parts) {
    combined.set(part, pos);
    pos += part.byteLength;
  }
  const actualHash = await sha256HexBytes(combined);
  return actualHash === expectedSha256 ? combined : null;
}

export function isConflictFileName(fileName: string): boolean {
  return CONFLICT_PATTERN.test(fileName.trim());
}

export function cleanTitleFromFileName(fileName: string): string {
  const base = fileName.trim().split(/[/\\]/).pop() ?? fileName.trim();
  const match = CONFLICT_PATTERN.exec(base);
  if (match) {
    return match[1].trim() || base.replace(/\.md$/i, '') || 'Note';
  }
  return (
    base
      .replace(/\.(markdown|md|txt)$/i, '')
      .trim() || 'Note'
  );
}

export function sanitizeFolderSegment(raw: string, fallback: string): string {
  const cleaned = raw
    .trim()
    .replace(/[\\/:*?"<>|\u0000-\u001F]+/g, ' ')
    .replace(/\.\./g, '')
    .trim()
    .replace(/^\.+|\.+$/g, '')
    .slice(0, 64);
  return cleaned || fallback;
}

export function isSafeRelativePath(path: string): boolean {
  if (!path || !path.trim() || path.startsWith('/') || path.startsWith('\\') || path.includes('\u0000')) {
    return false;
  }
  const parts = path.split(/[/\\]/);
  return parts.every((p) => p.length > 0 && p !== '..');
}

export function sanitizeAttachmentFileName(raw: string): string | null {
  const base = raw.trim().split(/[/\\]/).pop() ?? '';
  if (!base || base === '.' || base === '..' || base.includes('\u0000')) return null;
  const cleaned = base.replace(/[^a-zA-Z0-9._-]/g, '_').slice(0, 120);
  const ext = cleaned.split('.').pop()?.toLowerCase() ?? '';
  if (!['jpg', 'jpeg', 'png', 'webp'].includes(ext)) return null;
  return cleaned;
}

export function mimeForFileName(name: string): string {
  const ext = name.split('.').pop()?.toLowerCase() ?? '';
  if (ext === 'png') return 'image/png';
  if (ext === 'webp') return 'image/webp';
  return 'image/jpeg';
}
