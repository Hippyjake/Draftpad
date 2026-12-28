import { openDB, type DBSchema, type IDBPDatabase } from 'idb';
import type {
  AppPreferences,
  AttachmentRecord,
  NoteRecord,
  SyncEntityType,
  SyncStateRecord,
  SyncTarget,
  SyncTombstoneRecord,
  TemplateRecord,
} from './types';
import { generateSyncId } from './syncCodec';

interface DraftpadDB extends DBSchema {
  notes: { key: string; value: NoteRecord; indexes: { 'by-updated': number } };
  templates: { key: string; value: TemplateRecord };
  attachments: { key: string; value: AttachmentRecord };
  syncStates: { key: string; value: SyncStateRecord; indexes: { 'by-target': SyncTarget } };
  tombstones: { key: string; value: SyncTombstoneRecord };
  prefs: { key: string; value: unknown };
  handles: { key: string; value: FileSystemDirectoryHandle };
}

const DB_NAME = 'draftpad-web-vault';
const DB_VERSION = 1;
const TOMBSTONE_RETENTION_MS = 90 * 24 * 60 * 60 * 1000;

let dbPromise: Promise<IDBPDatabase<DraftpadDB>> | null = null;

function getDb(): Promise<IDBPDatabase<DraftpadDB>> {
  if (!dbPromise) {
    dbPromise = openDB<DraftpadDB>(DB_NAME, DB_VERSION, {
      upgrade(db) {
        const notesStore = db.createObjectStore('notes', { keyPath: 'syncId' });
        notesStore.createIndex('by-updated', 'updatedAt');
        db.createObjectStore('templates', { keyPath: 'syncId' });
        db.createObjectStore('attachments', { keyPath: 'fileName' });
        const syncStore = db.createObjectStore('syncStates', { keyPath: 'key' });
        syncStore.createIndex('by-target', 'target');
        db.createObjectStore('tombstones', { keyPath: 'key' });
        db.createObjectStore('prefs');
        db.createObjectStore('handles');
      },
    });
  }
  return dbPromise;
}

export async function ensureStarterContent(): Promise<void> {
  const db = await getDb();
  const existing = await db.count('notes');
  if (existing > 0) return;

  const now = Date.now();
  const seededFlag = await db.get('prefs', 'seeded');
  if (seededFlag) return;

  await db.put('notes', {
    syncId: 'dp_welcome_guide',
    title: 'Welcome to Draftpad Web',
    collection: 'Guides',
    isPinned: true,
    isConflictCopy: false,
    createdAt: now,
    updatedAt: now,
    content: `> [!TIP] Your local-first Markdown studio now lives in the browser too.

Draftpad Web saves every note offline inside your browser and stays compatible with **Draftpad Android** through both **Cloud Backup** and **Syncthing / Vault \`.zip\`**.

## Quick Checklist
- [x] Open Draftpad Web offline in any browser
- [ ] Sign in with Google in **Settings** to sync with Android Cloud Backup
- [ ] Link your **Syncthing folder** (Chrome/Edge) or import a **Vault \`.zip\`**
- [ ] Try the Quick Switcher with \`Ctrl/Cmd + K\`

## Linked Thinking
Use wiki-links like [[Field Note Checklist]] to build your [[Knowledge Graph]]. Add #tags anywhere to filter across collections.

\`\`\`markdown
> [!NOTE] Offline-first by default
> Edits are written locally first, then synced safely with Keep-Both conflict protection.
\`\`\`
`,
  });

  await db.put('notes', {
    syncId: 'dp_field_checklist',
    title: 'Field Note Checklist',
    collection: 'Inbox',
    isPinned: false,
    isConflictCopy: false,
    createdAt: now - 60_000,
    updatedAt: now - 60_000,
    content: `A compact template note showing interactive tasks and backlinks to [[Welcome to Draftpad Web]].

- [ ] Capture photo attachment by dragging an image onto the editor
- [ ] Tag with #fieldwork or #daily
- [x] Verify checklists update live in the **Tasks** view

## Quick Log
Everything you check off here updates the Markdown source immediately.
`,
  });

  await db.put('templates', {
    syncId: 'tpl_daily_log',
    name: 'Daily Field Log',
    description: 'Structured daily journal with priorities, tasks, and quick notes.',
    defaultTitle: 'Daily Log',
    collection: 'Journal',
    isConflictCopy: false,
    createdAt: now,
    updatedAt: now,
    content: `## {{title}} — {{date}}

### Top Priorities
- [ ] 
- [ ] 

### Notes & Observations
- Logged at {{time}}

### Wrap-Up
- [ ] Sync vault before closing
`,
  });

  await db.put('prefs', true, 'seeded');
}

export async function getAllNotes(): Promise<NoteRecord[]> {
  const db = await getDb();
  const list = await db.getAll('notes');
  return list.sort((a, b) => {
    if (a.isPinned !== b.isPinned) return a.isPinned ? -1 : 1;
    return b.updatedAt - a.updatedAt;
  });
}

export async function upsertNote(note: NoteRecord): Promise<void> {
  const db = await getDb();
  await db.put('notes', note);
}

export async function createNote(
  title: string,
  collection: string,
  content: string,
  isPinned = false
): Promise<NoteRecord> {
  const now = Date.now();
  const note: NoteRecord = {
    syncId: generateSyncId('dp'),
    title: title.trim() || 'Untitled Note',
    collection: collection.trim() || 'Inbox',
    content,
    isPinned,
    isConflictCopy: false,
    createdAt: now,
    updatedAt: now,
  };
  await upsertNote(note);
  return note;
}

export async function createConflictNoteCopy(
  title: string,
  collection: string,
  content: string,
  isPinned: boolean,
  timestampMs: number
): Promise<NoteRecord> {
  const stamp = new Date(timestampMs).toISOString().slice(11, 16).replace(':', '');
  const copy: NoteRecord = {
    syncId: generateSyncId('cf'),
    title: `${title.trim() || 'Note'} (Conflict ${stamp})`,
    collection: collection.trim() || 'Inbox',
    content,
    isPinned,
    isConflictCopy: true,
    createdAt: timestampMs,
    updatedAt: Date.now(),
  };
  await upsertNote(copy);
  return copy;
}

export async function deleteNoteWithTombstone(syncId: string, deletedAt = Date.now()): Promise<void> {
  const db = await getDb();
  await db.delete('notes', syncId);
  await db.put('tombstones', {
    key: `note:${syncId}`,
    entityType: 'note',
    syncId,
    deletedAt,
  });
}

export async function deleteNoteSilently(syncId: string, deletedAt: number): Promise<void> {
  await deleteNoteWithTombstone(syncId, deletedAt);
}

export async function getAllTemplates(): Promise<TemplateRecord[]> {
  const db = await getDb();
  const list = await db.getAll('templates');
  return list.sort((a, b) => a.name.localeCompare(b.name));
}

export async function upsertTemplate(tpl: TemplateRecord): Promise<void> {
  const db = await getDb();
  await db.put('templates', tpl);
}

export async function createConflictTemplateCopy(
  name: string,
  description: string,
  defaultTitle: string,
  collection: string,
  content: string,
  timestampMs: number
): Promise<TemplateRecord> {
  const stamp = new Date(timestampMs).toISOString().slice(11, 16).replace(':', '');
  const copy: TemplateRecord = {
    syncId: generateSyncId('cft'),
    name: `${name.trim() || 'Template'} (Conflict ${stamp})`,
    description,
    defaultTitle,
    collection,
    content,
    isConflictCopy: true,
    createdAt: timestampMs,
    updatedAt: Date.now(),
  };
  await upsertTemplate(copy);
  return copy;
}

export async function deleteTemplateWithTombstone(syncId: string, deletedAt = Date.now()): Promise<void> {
  const db = await getDb();
  await db.delete('templates', syncId);
  await db.put('tombstones', {
    key: `template:${syncId}`,
    entityType: 'template',
    syncId,
    deletedAt,
  });
}

export async function getAllAttachments(): Promise<AttachmentRecord[]> {
  const db = await getDb();
  return db.getAll('attachments');
}

export async function getAttachment(fileName: string): Promise<AttachmentRecord | undefined> {
  const db = await getDb();
  return db.get('attachments', fileName);
}

export async function saveAttachment(record: AttachmentRecord, overwrite = true): Promise<boolean> {
  const db = await getDb();
  if (!overwrite) {
    const exists = await db.get('attachments', record.fileName);
    if (exists) return false;
  }
  await db.put('attachments', record);
  return true;
}

export async function deleteAttachmentWithTombstone(fileName: string, deletedAt = Date.now()): Promise<void> {
  const db = await getDb();
  await db.delete('attachments', fileName);
  await db.put('tombstones', {
    key: `attachment:${fileName}`,
    entityType: 'attachment',
    syncId: fileName,
    deletedAt,
  });
}

export async function getSyncStatesForTarget(
  target: SyncTarget
): Promise<Map<string, SyncStateRecord>> {
  const db = await getDb();
  const list = await db.getAllFromIndex('syncStates', 'by-target', target);
  const map = new Map<string, SyncStateRecord>();
  for (const s of list) {
    map.set(`${s.entityType}:${s.syncId}`, s);
  }
  return map;
}

export async function upsertSyncState(
  target: SyncTarget,
  entityType: SyncEntityType,
  syncId: string,
  lastSyncedHash: string,
  lastSyncedAt = Date.now(),
  remotePath?: string
): Promise<void> {
  const db = await getDb();
  await db.put('syncStates', {
    key: `${target}:${entityType}:${syncId}`,
    target,
    entityType,
    syncId,
    lastSyncedHash,
    lastSyncedAt,
    remotePath,
  });
}

export async function deleteSyncState(
  target: SyncTarget,
  entityType: SyncEntityType,
  syncId: string
): Promise<void> {
  const db = await getDb();
  await db.delete('syncStates', `${target}:${entityType}:${syncId}`);
}

export async function getAllTombstones(): Promise<Map<string, SyncTombstoneRecord>> {
  const db = await getDb();
  const list = await db.getAll('tombstones');
  const map = new Map<string, SyncTombstoneRecord>();
  for (const t of list) {
    map.set(t.key, t);
  }
  return map;
}

export async function pruneOldTombstones(): Promise<void> {
  const db = await getDb();
  const cutoff = Date.now() - TOMBSTONE_RETENTION_MS;
  const list = await db.getAll('tombstones');
  for (const t of list) {
    if (t.deletedAt < cutoff) {
      await db.delete('tombstones', t.key);
    }
  }
}

export async function getPreferences(): Promise<AppPreferences> {
  const db = await getDb();
  const saved = (await db.get('prefs', 'appPrefs')) as Partial<AppPreferences> | undefined;
  let deviceId = saved?.deviceId;
  if (!deviceId) {
    deviceId = generateSyncId('web');
  }
  const prefs: AppPreferences = {
    themeMode: saved?.themeMode ?? 'system',
    deviceId,
    includePhotosCloud: saved?.includePhotosCloud ?? true,
    includeAttachmentsSyncthing: saved?.includeAttachmentsSyncthing ?? true,
    syncthingFolderName: saved?.syncthingFolderName ?? '',
    autoSyncOnOpenAndSave: saved?.autoSyncOnOpenAndSave ?? true,
    lastCloudSyncAt: saved?.lastCloudSyncAt ?? 0,
    lastSyncthingSyncAt: saved?.lastSyncthingSyncAt ?? 0,
  };
  if (!saved?.deviceId) {
    await db.put('prefs', prefs, 'appPrefs');
  }
  return prefs;
}

export async function savePreferences(prefs: AppPreferences): Promise<void> {
  const db = await getDb();
  await db.put('prefs', prefs, 'appPrefs');
}

export async function saveSyncthingHandle(handle: FileSystemDirectoryHandle): Promise<void> {
  const db = await getDb();
  await db.put('handles', handle, 'syncthing');
}

export async function getSyncthingHandle(): Promise<FileSystemDirectoryHandle | undefined> {
  const db = await getDb();
  return db.get('handles', 'syncthing');
}

export async function clearSyncthingHandle(): Promise<void> {
  const db = await getDb();
  await db.delete('handles', 'syncthing');
}
