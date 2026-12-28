import JSZip from 'jszip';
import {
  cleanTitleFromFileName,
  isSafeRelativePath,
  mimeForFileName,
  sanitizeAttachmentFileName,
  sanitizeFolderSegment,
} from './syncCodec';
import type { AttachmentRecord, ConflictPolicy, NoteRecord, TemplateRecord } from './types';
import {
  createNote,
  getAllAttachments,
  getAllNotes,
  getAllTemplates,
  saveAttachment,
  upsertNote,
  upsertTemplate,
} from './db';

const MANIFEST_FILE_NAME = 'draftpad_manifest.json';
const TEMPLATES_FOLDER = '_templates';
const ATTACHMENTS_FOLDER = '_attachments';
const MAX_ENTRIES = 3000;
const MAX_SINGLE_NOTE_BYTES = 2 * 1024 * 1024;
const MAX_SINGLE_ATTACHMENT_BYTES = 10 * 1024 * 1024;

export interface VaultZipPreview {
  sourceName: string;
  schemaVersion: number;
  notes: Array<{
    title: string;
    collection: string;
    content: string;
    isPinned: boolean;
    createdAt: number;
    updatedAt: number;
  }>;
  templates: Array<{
    name: string;
    description: string;
    defaultTitle: string;
    collection: string;
    content: string;
    createdAt: number;
    updatedAt: number;
  }>;
  attachments: AttachmentRecord[];
  rejectedUnsafe: number;
}

export interface VaultRestoreResult {
  notesAdded: number;
  notesReplaced: number;
  notesSkipped: number;
  templatesAdded: number;
  attachmentsAdded: number;
}

function ensureUniquePath(rawPath: string, usedLower: Set<string>): string {
  if (!usedLower.has(rawPath.toLowerCase())) return rawPath;
  const dot = rawPath.lastIndexOf('.');
  const base = dot >= 0 ? rawPath.slice(0, dot) : rawPath;
  const ext = dot >= 0 ? rawPath.slice(dot + 1) : 'md';
  let n = 2;
  while (usedLower.has(`${base}_${n}.${ext}`.toLowerCase())) n++;
  return `${base}_${n}.${ext}`;
}

export async function exportVaultZip(): Promise<{ blob: Blob; fileName: string }> {
  const zip = new JSZip();
  const [notes, templates, attachments] = await Promise.all([
    getAllNotes(),
    getAllTemplates(),
    getAllAttachments(),
  ]);
  const used = new Set<string>();
  const now = Date.now();

  const manifestNotes: Array<Record<string, unknown>> = [];
  for (const note of notes) {
    const col = sanitizeFolderSegment(note.collection, 'Inbox');
    const title = sanitizeFolderSegment(note.title, 'Untitled_Note');
    const path = ensureUniquePath(`${col}/${title}.md`, used);
    used.add(path.toLowerCase());
    zip.file(path, note.content, { date: new Date(Math.max(0, note.updatedAt)) });
    manifestNotes.push({
      title: note.title.trim() || 'Untitled Note',
      collection: note.collection.trim() || 'Inbox',
      isPinned: note.isPinned,
      createdAt: note.createdAt,
      updatedAt: note.updatedAt,
      relativePath: path,
    });
  }

  const manifestTemplates: Array<Record<string, unknown>> = [];
  for (const tpl of templates) {
    const safeName = sanitizeFolderSegment(tpl.name, 'Custom_Template');
    const path = ensureUniquePath(`${TEMPLATES_FOLDER}/${safeName}.md`, used);
    used.add(path.toLowerCase());
    zip.file(path, tpl.content, { date: new Date(Math.max(0, tpl.updatedAt)) });
    manifestTemplates.push({
      name: tpl.name.trim() || 'Custom Template',
      description: tpl.description.trim(),
      defaultTitle: tpl.defaultTitle.trim() || tpl.name.trim() || 'Untitled Note',
      collection: tpl.collection.trim() || 'Inbox',
      createdAt: tpl.createdAt,
      updatedAt: tpl.updatedAt,
      relativePath: path,
    });
  }

  let attachmentCount = 0;
  for (const att of attachments) {
    const safeBase = sanitizeAttachmentFileName(att.fileName);
    if (!safeBase) continue;
    const path = `${ATTACHMENTS_FOLDER}/${safeBase}`;
    if (used.has(path.toLowerCase())) continue;
    used.add(path.toLowerCase());
    zip.file(path, att.bytes, { date: new Date(Math.max(0, att.updatedAt)) });
    attachmentCount++;
  }

  zip.file(
    MANIFEST_FILE_NAME,
    JSON.stringify(
      {
        schemaVersion: 2,
        app: 'Draftpad',
        appVersion: '5.0-web',
        exportedAt: now,
        noteCount: manifestNotes.length,
        templateCount: manifestTemplates.length,
        attachmentCount,
        notes: manifestNotes,
        templates: manifestTemplates,
      },
      null,
      2
    )
  );

  const blob = await zip.generateAsync({ type: 'blob' });
  const dateStr = new Date(now).toISOString().slice(0, 10);
  return { blob, fileName: `Draftpad_Backup_${dateStr}.zip` };
}

export async function readVaultZipFile(file: File): Promise<VaultZipPreview> {
  const zip = await JSZip.loadAsync(file);
  const rawNotes = new Map<string, string>();
  const rawTemplates = new Map<string, string>();
  const attachments: AttachmentRecord[] = [];
  let manifestText: string | null = null;
  let rejectedUnsafe = 0;
  let count = 0;

  for (const [rawName, entry] of Object.entries(zip.files)) {
    count++;
    if (count > MAX_ENTRIES) {
      throw new Error(`Backup archive exceeds maximum limit of ${MAX_ENTRIES} entries.`);
    }
    if (entry.dir) continue;
    const normalized = rawName.replace(/\\/g, '/').replace(/^\.\//, '');
    if (!isSafeRelativePath(normalized)) {
      rejectedUnsafe++;
      continue;
    }
    if (normalized.startsWith('__MACOSX/') || normalized.endsWith('.DS_Store')) continue;

    if (normalized.toLowerCase() === MANIFEST_FILE_NAME.toLowerCase()) {
      const text = await entry.async('string');
      if (text.length <= MAX_SINGLE_NOTE_BYTES) manifestText = text;
      continue;
    }

    if (normalized.toLowerCase().startsWith(`${ATTACHMENTS_FOLDER}/`)) {
      const safeName = sanitizeAttachmentFileName(normalized);
      if (!safeName) continue;
      const bytes = await entry.async('arraybuffer');
      if (bytes.byteLength > MAX_SINGLE_ATTACHMENT_BYTES) continue;
      attachments.push({
        fileName: safeName,
        mimeType: mimeForFileName(safeName),
        bytes,
        updatedAt: entry.date?.getTime() || Date.now(),
      });
      continue;
    }

    const ext = normalized.split('.').pop()?.toLowerCase() ?? '';
    if (!['md', 'markdown', 'txt'].includes(ext)) continue;
    const text = await entry.async('string');
    if (text.length > MAX_SINGLE_NOTE_BYTES) continue;

    if (normalized.toLowerCase().startsWith(`${TEMPLATES_FOLDER}/`)) {
      rawTemplates.set(normalized, text);
    } else {
      rawNotes.set(normalized, text);
    }
  }

  let schemaVersion = 1;
  const noteMetaByPath = new Map<string, Record<string, unknown>>();
  const tplMetaByPath = new Map<string, Record<string, unknown>>();

  if (manifestText) {
    try {
      const parsed = JSON.parse(manifestText) as {
        schemaVersion?: number;
        notes?: Array<Record<string, unknown>>;
        templates?: Array<Record<string, unknown>>;
      };
      if (typeof parsed.schemaVersion === 'number') schemaVersion = parsed.schemaVersion;
      for (const n of parsed.notes ?? []) {
        if (typeof n.relativePath === 'string') noteMetaByPath.set(n.relativePath, n);
      }
      for (const t of parsed.templates ?? []) {
        if (typeof t.relativePath === 'string') tplMetaByPath.set(t.relativePath, t);
      }
    } catch {
      // Fallback to filename-derived metadata
    }
  }

  const now = Date.now();
  const notes = Array.from(rawNotes.entries()).map(([path, content]) => {
    const meta = noteMetaByPath.get(path);
    const fallbackCol = path.includes('/') ? path.slice(0, path.lastIndexOf('/')) : 'Inbox';
    return {
      title: typeof meta?.title === 'string' ? meta.title : cleanTitleFromFileName(path),
      collection: typeof meta?.collection === 'string' ? meta.collection : fallbackCol || 'Inbox',
      content,
      isPinned: Boolean(meta?.isPinned),
      createdAt: typeof meta?.createdAt === 'number' ? meta.createdAt : now,
      updatedAt: typeof meta?.updatedAt === 'number' ? meta.updatedAt : now,
    };
  });

  const templates = Array.from(rawTemplates.entries()).map(([path, content]) => {
    const meta = tplMetaByPath.get(path);
    return {
      name: typeof meta?.name === 'string' ? meta.name : cleanTitleFromFileName(path),
      description: typeof meta?.description === 'string' ? meta.description : '',
      defaultTitle:
        typeof meta?.defaultTitle === 'string' ? meta.defaultTitle : cleanTitleFromFileName(path),
      collection: typeof meta?.collection === 'string' ? meta.collection : 'Inbox',
      content,
      createdAt: typeof meta?.createdAt === 'number' ? meta.createdAt : now,
      updatedAt: typeof meta?.updatedAt === 'number' ? meta.updatedAt : now,
    };
  });

  return { sourceName: file.name, schemaVersion, notes, templates, attachments, rejectedUnsafe };
}

export async function restoreVaultZip(
  preview: VaultZipPreview,
  policy: ConflictPolicy
): Promise<VaultRestoreResult> {
  const existingNotes = await getAllNotes();
  const byTitleCol = new Map<string, NoteRecord>(
    existingNotes.map((n) => [`${n.collection.toLowerCase()}::${n.title.toLowerCase()}`, n])
  );
  const existingTpls = await getAllTemplates();
  const tplByName = new Map<string, TemplateRecord>(
    existingTpls.map((t) => [t.name.toLowerCase(), t])
  );

  let notesAdded = 0;
  let notesReplaced = 0;
  let notesSkipped = 0;
  let templatesAdded = 0;
  let attachmentsAdded = 0;

  for (const n of preview.notes) {
    const key = `${n.collection.toLowerCase()}::${n.title.toLowerCase()}`;
    const existing = byTitleCol.get(key);
    if (!existing) {
      await createNote(n.title, n.collection, n.content, n.isPinned);
      notesAdded++;
    } else if (policy === 'skip') {
      notesSkipped++;
    } else if (policy === 'replace') {
      await upsertNote({
        ...existing,
        content: n.content,
        isPinned: n.isPinned,
        updatedAt: Date.now(),
      });
      notesReplaced++;
    } else {
      await createNote(`${n.title} (Imported)`, n.collection, n.content, n.isPinned);
      notesAdded++;
    }
  }

  for (const t of preview.templates) {
    const existing = tplByName.get(t.name.toLowerCase());
    if (!existing) {
      await upsertTemplate({
        syncId: `tpl_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 8)}`,
        name: t.name,
        description: t.description,
        defaultTitle: t.defaultTitle,
        collection: t.collection,
        content: t.content,
        isConflictCopy: false,
        createdAt: t.createdAt,
        updatedAt: Date.now(),
      });
      templatesAdded++;
    } else if (policy === 'replace') {
      await upsertTemplate({ ...existing, ...t, updatedAt: Date.now() });
    }
  }

  for (const a of preview.attachments) {
    if (await saveAttachment(a, false)) attachmentsAdded++;
  }

  return { notesAdded, notesReplaced, notesSkipped, templatesAdded, attachmentsAdded };
}
