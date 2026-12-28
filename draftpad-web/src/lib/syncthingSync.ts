import {
  clearSyncthingHandle,
  createConflictNoteCopy,
  createConflictTemplateCopy,
  deleteNoteSilently,
  deleteSyncState,
  deleteTemplateWithTombstone,
  getAllAttachments,
  getAllNotes,
  getAllTemplates,
  getAllTombstones,
  getPreferences,
  getSyncthingHandle,
  getSyncStatesForTarget,
  pruneOldTombstones,
  saveAttachment,
  saveSyncthingHandle,
  upsertNote,
  upsertSyncState,
  upsertTemplate,
} from './db';
import {
  cleanTitleFromFileName,
  isConflictFileName,
  isSafeRelativePath,
  mimeForFileName,
  noteHash,
  sanitizeAttachmentFileName,
  sanitizeFolderSegment,
  sha256HexText,
  templateHash,
  threeWayMerge,
} from './syncCodec';
import type { SyncRunSummary } from './types';

const MANIFEST_FILE = 'draftpad_sync_manifest.json';

interface ManifestNote {
  syncId: string;
  title: string;
  collection: string;
  relativePath: string;
  isPinned: boolean;
  createdAt: number;
  updatedAt: number;
  contentHash: string;
  deleted: boolean;
  deviceId: string;
}

interface ManifestTemplate {
  syncId: string;
  name: string;
  description: string;
  defaultTitle: string;
  collection: string;
  relativePath: string;
  createdAt: number;
  updatedAt: number;
  contentHash: string;
  deleted: boolean;
  deviceId: string;
}

interface SyncManifest {
  notes: Map<string, ManifestNote>;
  templates: Map<string, ManifestTemplate>;
}

interface ScannedFile {
  name: string;
  relativePath: string;
  handle: FileSystemFileHandle;
  lastModified: number;
}

export function isFileSystemAccessSupported(): boolean {
  return typeof window !== 'undefined' && typeof window.showDirectoryPicker === 'function';
}

export async function pickSyncthingFolder(): Promise<string> {
  if (!isFileSystemAccessSupported() || !window.showDirectoryPicker) {
    throw new Error(
      'Direct folder sync requires Chrome, Edge, Brave, or Opera. Use Cloud Backup or Vault .zip on this browser.'
    );
  }
  const handle = await window.showDirectoryPicker({ mode: 'readwrite' });
  await saveSyncthingHandle(handle);
  return handle.name;
}

export async function disconnectSyncthingFolder(): Promise<void> {
  await clearSyncthingHandle();
}

async function ensurePermission(
  handle: FileSystemDirectoryHandle,
  interactive: boolean
): Promise<boolean> {
  if (!handle.queryPermission) return true;
  const current = await handle.queryPermission({ mode: 'readwrite' });
  if (current === 'granted') return true;
  if (!interactive || !handle.requestPermission) return false;
  return (await handle.requestPermission({ mode: 'readwrite' })) === 'granted';
}

async function scanTree(root: FileSystemDirectoryHandle): Promise<Map<string, ScannedFile>> {
  const result = new Map<string, ScannedFile>();

  async function walk(dir: FileSystemDirectoryHandle, prefix: string): Promise<void> {
    for await (const [name, entry] of dir.entries()) {
      if (name.startsWith('.st') || name === '.Trash') continue;
      const rel = prefix ? `${prefix}/${name}` : name;
      if (!isSafeRelativePath(rel)) continue;
      if (entry.kind === 'directory') {
        await walk(entry as FileSystemDirectoryHandle, rel);
      } else {
        const fh = entry as FileSystemFileHandle;
        const file = await fh.getFile();
        result.set(rel, {
          name,
          relativePath: rel,
          handle: fh,
          lastModified: file.lastModified || Date.now(),
        });
      }
    }
  }

  await walk(root, '');
  return result;
}

async function getFileHandleForWrite(
  root: FileSystemDirectoryHandle,
  relativePath: string
): Promise<FileSystemFileHandle> {
  const parts = relativePath.split('/').filter((p) => p && p !== '..');
  let dir = root;
  for (let i = 0; i < parts.length - 1; i++) {
    dir = await dir.getDirectoryHandle(parts[i], { create: true });
  }
  return dir.getFileHandle(parts[parts.length - 1], { create: true });
}

async function writeTextFile(
  root: FileSystemDirectoryHandle,
  relativePath: string,
  text: string
): Promise<void> {
  const fh = await getFileHandleForWrite(root, relativePath);
  const writable = await fh.createWritable();
  await writable.write(text);
  await writable.close();
}

async function writeBytesFile(
  root: FileSystemDirectoryHandle,
  relativePath: string,
  bytes: ArrayBuffer
): Promise<void> {
  const fh = await getFileHandleForWrite(root, relativePath);
  const writable = await fh.createWritable();
  await writable.write(bytes);
  await writable.close();
}

async function deleteFileAtPath(
  root: FileSystemDirectoryHandle,
  relativePath: string
): Promise<void> {
  try {
    const parts = relativePath.split('/').filter((p) => p && p !== '..');
    let dir = root;
    for (let i = 0; i < parts.length - 1; i++) {
      dir = await dir.getDirectoryHandle(parts[i]);
    }
    await dir.removeEntry(parts[parts.length - 1]);
  } catch {
    // Ignore already removed files
  }
}

function parseManifest(raw: string): SyncManifest {
  const manifest: SyncManifest = { notes: new Map(), templates: new Map() };
  try {
    const root = JSON.parse(raw) as { notes?: unknown[]; templates?: unknown[] };
    if (Array.isArray(root.notes)) {
      for (const item of root.notes) {
        if (!item || typeof item !== 'object') continue;
        const o = item as Record<string, unknown>;
        const sid = typeof o.syncId === 'string' ? o.syncId : '';
        const rel = typeof o.relativePath === 'string' ? o.relativePath : '';
        if (!sid || !isSafeRelativePath(rel)) continue;
        manifest.notes.set(sid, {
          syncId: sid,
          title: typeof o.title === 'string' ? o.title : 'Untitled Note',
          collection: typeof o.collection === 'string' ? o.collection : 'Inbox',
          relativePath: rel,
          isPinned: Boolean(o.isPinned),
          createdAt: typeof o.createdAt === 'number' ? o.createdAt : 1,
          updatedAt: typeof o.updatedAt === 'number' ? o.updatedAt : 1,
          contentHash: typeof o.contentHash === 'string' ? o.contentHash : '',
          deleted: Boolean(o.deleted),
          deviceId: typeof o.deviceId === 'string' ? o.deviceId : '',
        });
      }
    }
    if (Array.isArray(root.templates)) {
      for (const item of root.templates) {
        if (!item || typeof item !== 'object') continue;
        const o = item as Record<string, unknown>;
        const sid = typeof o.syncId === 'string' ? o.syncId : '';
        const rel = typeof o.relativePath === 'string' ? o.relativePath : '';
        if (!sid || !isSafeRelativePath(rel)) continue;
        manifest.templates.set(sid, {
          syncId: sid,
          name: typeof o.name === 'string' ? o.name : 'Template',
          description: typeof o.description === 'string' ? o.description : '',
          defaultTitle: typeof o.defaultTitle === 'string' ? o.defaultTitle : 'Untitled Note',
          collection: typeof o.collection === 'string' ? o.collection : 'Inbox',
          relativePath: rel,
          createdAt: typeof o.createdAt === 'number' ? o.createdAt : 1,
          updatedAt: typeof o.updatedAt === 'number' ? o.updatedAt : 1,
          contentHash: typeof o.contentHash === 'string' ? o.contentHash : '',
          deleted: Boolean(o.deleted),
          deviceId: typeof o.deviceId === 'string' ? o.deviceId : '',
        });
      }
    }
  } catch {
    // Return empty manifest on malformed JSON
  }
  return manifest;
}

function encodeManifest(manifest: SyncManifest, updatedAt: number): string {
  return JSON.stringify(
    {
      schemaVersion: 1,
      updatedAt,
      notes: Array.from(manifest.notes.values()).sort((a, b) => a.syncId.localeCompare(b.syncId)),
      templates: Array.from(manifest.templates.values()).sort((a, b) =>
        a.syncId.localeCompare(b.syncId)
      ),
    },
    null,
    2
  );
}

function buildNoteRelativePath(
  collection: string,
  title: string,
  syncId: string,
  usedPaths: Set<string>
): string {
  const colDir = sanitizeFolderSegment(collection, 'Inbox');
  const baseName = sanitizeFolderSegment(title, 'Note');
  const primary = `${colDir}/${baseName}.md`;
  if (!usedPaths.has(primary)) return primary;
  return `${colDir}/${baseName}_${syncId.slice(0, 6)}.md`;
}

export async function runSyncthingFolderSync(
  includeAttachments: boolean,
  interactivePermission: boolean,
  onProgress: (text: string) => void = () => {}
): Promise<SyncRunSummary> {
  const now = Date.now();
  const emptyFail = (errorMessage: string): SyncRunSummary => ({
    target: 'syncthing',
    timestampMs: now,
    uploaded: 0,
    downloaded: 0,
    deleted: 0,
    conflictsCreated: 0,
    skipped: 0,
    errorMessage,
  });

  if (!isFileSystemAccessSupported()) {
    return emptyFail('Direct folder sync requires Chrome, Edge, Brave, or Opera.');
  }
  const root = await getSyncthingHandle();
  if (!root) {
    return emptyFail('No Syncthing folder connected.');
  }
  const granted = await ensurePermission(root, interactivePermission);
  if (!granted) {
    return emptyFail('Folder permission needed — click Sync Now to re-approve access.');
  }

  let uploaded = 0;
  let downloaded = 0;
  let deleted = 0;
  let conflicts = 0;
  let skipped = 0;

  try {
    onProgress('Scanning Syncthing folder…');
    const scanned = await scanTree(root);
    const manifestEntry = scanned.get(MANIFEST_FILE);
    const manifest = manifestEntry
      ? parseManifest(await (await manifestEntry.handle.getFile()).text())
      : { notes: new Map(), templates: new Map() };

    const prefs = await getPreferences();
    const deviceId = prefs.deviceId;
    const syncStates = await getSyncStatesForTarget('syncthing');
    const tombstones = await getAllTombstones();

    // --- 1. Handle .sync-conflict-* Markdown files ---
    for (const file of scanned.values()) {
      if (
        !file.relativePath.toLowerCase().endsWith('.md') ||
        file.relativePath.startsWith('_templates/') ||
        !isConflictFileName(file.name)
      ) {
        continue;
      }
      const raw = await (await file.handle.getFile()).text();
      const hash = await sha256HexText(raw);
      const conflictId = `st_conflict_${file.relativePath}`;
      if (syncStates.get(`note:${conflictId}`)?.lastSyncedHash === hash) continue;
      const cleanTitle = cleanTitleFromFileName(file.name);
      const col = file.relativePath.includes('/')
        ? file.relativePath.slice(0, file.relativePath.lastIndexOf('/')) || 'Inbox'
        : 'Inbox';
      await createConflictNoteCopy(cleanTitle, col, raw, false, file.lastModified || now);
      await upsertSyncState('syncthing', 'note', conflictId, hash, now, file.relativePath);
      conflicts++;
    }

    // --- 2. Two-way merge Notes ---
    onProgress('Syncing notes…');
    const localNotesList = await getAllNotes();
    const localNotes = new Map(localNotesList.map((n) => [n.syncId, n]));
    const handledPaths = new Set<string>();
    const allNoteIds = new Set([...localNotes.keys(), ...manifest.notes.keys()]);

    for (const syncId of allNoteIds) {
      const localNote = localNotes.get(syncId);
      const localHash = localNote
        ? await noteHash(localNote.title, localNote.collection, localNote.content, localNote.isPinned)
        : null;
      const localTomb = tombstones.get(`note:${syncId}`);
      const remoteMeta = manifest.notes.get(syncId);
      const base = syncStates.get(`note:${syncId}`);

      if (remoteMeta && isSafeRelativePath(remoteMeta.relativePath)) {
        handledPaths.add(remoteMeta.relativePath);
      }

      if (remoteMeta?.deleted && !localNote) continue;

      if (localTomb && !localNote) {
        if (remoteMeta && !remoteMeta.deleted && localTomb.deletedAt >= remoteMeta.updatedAt) {
          await deleteFileAtPath(root, remoteMeta.relativePath);
          manifest.notes.set(syncId, {
            ...remoteMeta,
            deleted: true,
            updatedAt: localTomb.deletedAt,
            deviceId,
          });
          await deleteSyncState('syncthing', 'note', syncId);
          deleted++;
        } else if (remoteMeta && !remoteMeta.deleted && remoteMeta.updatedAt > localTomb.deletedAt) {
          const rf = scanned.get(remoteMeta.relativePath);
          if (rf) {
            const body = await (await rf.handle.getFile()).text();
            await upsertNote({
              syncId,
              title: remoteMeta.title,
              collection: remoteMeta.collection,
              content: body,
              isPinned: remoteMeta.isPinned,
              isConflictCopy: false,
              createdAt: remoteMeta.createdAt,
              updatedAt: remoteMeta.updatedAt,
            });
            const h = await noteHash(remoteMeta.title, remoteMeta.collection, body, remoteMeta.isPinned);
            await upsertSyncState('syncthing', 'note', syncId, h, now, remoteMeta.relativePath);
            downloaded++;
          }
        }
        continue;
      }

      if (remoteMeta?.deleted && localNote && localHash) {
        const localUnchanged = base && base.lastSyncedHash === localHash;
        if (localUnchanged || (remoteMeta.updatedAt > localNote.updatedAt + 1000 && base)) {
          await deleteNoteSilently(syncId, remoteMeta.updatedAt);
          await deleteSyncState('syncthing', 'note', syncId);
          deleted++;
          continue;
        }
      }

      if (localNote && localHash && (!remoteMeta || remoteMeta.deleted)) {
        const relPath = buildNoteRelativePath(localNote.collection, localNote.title, syncId, handledPaths);
        handledPaths.add(relPath);
        await writeTextFile(root, relPath, localNote.content);
        manifest.notes.set(syncId, {
          syncId,
          title: localNote.title,
          collection: localNote.collection,
          relativePath: relPath,
          isPinned: localNote.isPinned,
          createdAt: localNote.createdAt,
          updatedAt: localNote.updatedAt,
          contentHash: localHash,
          deleted: false,
          deviceId,
        });
        await upsertSyncState('syncthing', 'note', syncId, localHash, now, relPath);
        uploaded++;
      } else if (!localNote && remoteMeta && !remoteMeta.deleted) {
        const rf = scanned.get(remoteMeta.relativePath);
        if (!rf) continue;
        const body = await (await rf.handle.getFile()).text();
        await upsertNote({
          syncId,
          title: remoteMeta.title,
          collection: remoteMeta.collection,
          content: body,
          isPinned: remoteMeta.isPinned,
          isConflictCopy: false,
          createdAt: remoteMeta.createdAt,
          updatedAt: remoteMeta.updatedAt,
        });
        const h = await noteHash(remoteMeta.title, remoteMeta.collection, body, remoteMeta.isPinned);
        await upsertSyncState('syncthing', 'note', syncId, h, now, remoteMeta.relativePath);
        downloaded++;
      } else if (localNote && localHash && remoteMeta && !remoteMeta.deleted) {
        const rf = scanned.get(remoteMeta.relativePath);
        if (!rf) {
          const relPath = buildNoteRelativePath(localNote.collection, localNote.title, syncId, handledPaths);
          await writeTextFile(root, relPath, localNote.content);
          manifest.notes.set(syncId, {
            ...remoteMeta,
            relativePath: relPath,
            contentHash: localHash,
            updatedAt: localNote.updatedAt,
            deviceId,
          });
          await upsertSyncState('syncthing', 'note', syncId, localHash, now, relPath);
          uploaded++;
          continue;
        }
        const remoteBody = await (await rf.handle.getFile()).text();
        const remoteHash = await noteHash(
          remoteMeta.title,
          remoteMeta.collection,
          remoteBody,
          remoteMeta.isPinned
        );
        const action = threeWayMerge(localHash, remoteHash, base?.lastSyncedHash);
        if (action === 'no_op') {
          if (base?.lastSyncedHash !== localHash) {
            await upsertSyncState('syncthing', 'note', syncId, localHash, now, remoteMeta.relativePath);
          }
          skipped++;
        } else if (action === 'push_local') {
          const relPath = buildNoteRelativePath(localNote.collection, localNote.title, syncId, handledPaths);
          if (relPath !== remoteMeta.relativePath) {
            await deleteFileAtPath(root, remoteMeta.relativePath);
          }
          handledPaths.add(relPath);
          await writeTextFile(root, relPath, localNote.content);
          manifest.notes.set(syncId, {
            ...remoteMeta,
            title: localNote.title,
            collection: localNote.collection,
            relativePath: relPath,
            isPinned: localNote.isPinned,
            updatedAt: localNote.updatedAt,
            contentHash: localHash,
            deviceId,
          });
          await upsertSyncState('syncthing', 'note', syncId, localHash, now, relPath);
          uploaded++;
        } else if (action === 'pull_remote') {
          await upsertNote({
            syncId,
            title: remoteMeta.title,
            collection: remoteMeta.collection,
            content: remoteBody,
            isPinned: remoteMeta.isPinned,
            isConflictCopy: localNote.isConflictCopy,
            createdAt: remoteMeta.createdAt,
            updatedAt: remoteMeta.updatedAt,
          });
          await upsertSyncState('syncthing', 'note', syncId, remoteHash, now, remoteMeta.relativePath);
          downloaded++;
        } else {
          await createConflictNoteCopy(
            remoteMeta.title,
            remoteMeta.collection,
            remoteBody,
            remoteMeta.isPinned,
            remoteMeta.updatedAt || now
          );
          await writeTextFile(root, remoteMeta.relativePath, localNote.content);
          manifest.notes.set(syncId, {
            ...remoteMeta,
            title: localNote.title,
            collection: localNote.collection,
            isPinned: localNote.isPinned,
            updatedAt: now,
            contentHash: localHash,
            deviceId,
          });
          await upsertSyncState('syncthing', 'note', syncId, localHash, now, remoteMeta.relativePath);
          conflicts++;
        }
      }
    }

    // Import untracked .md files dropped directly in the Syncthing folder
    for (const file of scanned.values()) {
      if (!file.relativePath.toLowerCase().endsWith('.md')) continue;
      if (file.relativePath.startsWith('_templates/') || file.relativePath.startsWith('_attachments/')) continue;
      if (isConflictFileName(file.name) || handledPaths.has(file.relativePath)) continue;

      const body = await (await file.handle.getFile()).text();
      const title = cleanTitleFromFileName(file.name);
      const col = file.relativePath.includes('/')
        ? file.relativePath.slice(0, file.relativePath.lastIndexOf('/')) || 'Inbox'
        : 'Inbox';
      const newSyncId = `st_${(await sha256HexText(file.relativePath)).slice(0, 24)}`;
      if (tombstones.has(`note:${newSyncId}`)) continue;
      const h = await noteHash(title, col, body, false);
      await upsertNote({
        syncId: newSyncId,
        title,
        collection: col,
        content: body,
        isPinned: false,
        isConflictCopy: false,
        createdAt: file.lastModified || now,
        updatedAt: file.lastModified || now,
      });
      manifest.notes.set(newSyncId, {
        syncId: newSyncId,
        title,
        collection: col,
        relativePath: file.relativePath,
        isPinned: false,
        createdAt: file.lastModified || now,
        updatedAt: file.lastModified || now,
        contentHash: h,
        deleted: false,
        deviceId,
      });
      await upsertSyncState('syncthing', 'note', newSyncId, h, now, file.relativePath);
      handledPaths.add(file.relativePath);
      downloaded++;
    }

    // --- 3. Two-way merge Templates ---
    onProgress('Syncing templates…');
    const localTplsList = await getAllTemplates();
    const localTpls = new Map(localTplsList.map((t) => [t.syncId, t]));
    const allTplIds = new Set([...localTpls.keys(), ...manifest.templates.keys()]);

    for (const syncId of allTplIds) {
      const localTpl = localTpls.get(syncId);
      const localHash = localTpl
        ? await templateHash(
            localTpl.name,
            localTpl.description,
            localTpl.defaultTitle,
            localTpl.collection,
            localTpl.content
          )
        : null;
      const localTomb = tombstones.get(`template:${syncId}`);
      const remoteMeta = manifest.templates.get(syncId);
      const base = syncStates.get(`template:${syncId}`);

      if (localTomb && !localTpl) {
        if (remoteMeta && !remoteMeta.deleted && localTomb.deletedAt >= remoteMeta.updatedAt) {
          await deleteFileAtPath(root, remoteMeta.relativePath);
          manifest.templates.set(syncId, {
            ...remoteMeta,
            deleted: true,
            updatedAt: localTomb.deletedAt,
            deviceId,
          });
          await deleteSyncState('syncthing', 'template', syncId);
          deleted++;
        }
        continue;
      }

      if (remoteMeta?.deleted && localTpl && base?.lastSyncedHash === localHash) {
        await deleteTemplateWithTombstone(syncId, remoteMeta.updatedAt);
        await deleteSyncState('syncthing', 'template', syncId);
        deleted++;
        continue;
      }

      if (localTpl && localHash && (!remoteMeta || remoteMeta.deleted)) {
        const relPath = `_templates/${sanitizeFolderSegment(localTpl.name, 'Template')}_${syncId.slice(0, 6)}.md`;
        await writeTextFile(root, relPath, localTpl.content);
        manifest.templates.set(syncId, {
          syncId,
          name: localTpl.name,
          description: localTpl.description,
          defaultTitle: localTpl.defaultTitle,
          collection: localTpl.collection,
          relativePath: relPath,
          createdAt: localTpl.createdAt,
          updatedAt: localTpl.updatedAt,
          contentHash: localHash,
          deleted: false,
          deviceId,
        });
        await upsertSyncState('syncthing', 'template', syncId, localHash, now, relPath);
        uploaded++;
      } else if (!localTpl && remoteMeta && !remoteMeta.deleted) {
        const rf = scanned.get(remoteMeta.relativePath);
        if (!rf) continue;
        const body = await (await rf.handle.getFile()).text();
        await upsertTemplate({
          syncId,
          name: remoteMeta.name,
          description: remoteMeta.description,
          defaultTitle: remoteMeta.defaultTitle,
          collection: remoteMeta.collection,
          content: body,
          isConflictCopy: false,
          createdAt: remoteMeta.createdAt,
          updatedAt: remoteMeta.updatedAt,
        });
        const h = await templateHash(
          remoteMeta.name,
          remoteMeta.description,
          remoteMeta.defaultTitle,
          remoteMeta.collection,
          body
        );
        await upsertSyncState('syncthing', 'template', syncId, h, now, remoteMeta.relativePath);
        downloaded++;
      } else if (localTpl && localHash && remoteMeta && !remoteMeta.deleted) {
        const rf = scanned.get(remoteMeta.relativePath);
        if (!rf) continue;
        const body = await (await rf.handle.getFile()).text();
        const remoteHash = await templateHash(
          remoteMeta.name,
          remoteMeta.description,
          remoteMeta.defaultTitle,
          remoteMeta.collection,
          body
        );
        const action = threeWayMerge(localHash, remoteHash, base?.lastSyncedHash);
        if (action === 'no_op') {
          skipped++;
        } else if (action === 'push_local') {
          await writeTextFile(root, remoteMeta.relativePath, localTpl.content);
          manifest.templates.set(syncId, {
            ...remoteMeta,
            name: localTpl.name,
            description: localTpl.description,
            defaultTitle: localTpl.defaultTitle,
            collection: localTpl.collection,
            updatedAt: localTpl.updatedAt,
            contentHash: localHash,
            deviceId,
          });
          await upsertSyncState('syncthing', 'template', syncId, localHash, now, remoteMeta.relativePath);
          uploaded++;
        } else if (action === 'pull_remote') {
          await upsertTemplate({
            syncId,
            name: remoteMeta.name,
            description: remoteMeta.description,
            defaultTitle: remoteMeta.defaultTitle,
            collection: remoteMeta.collection,
            content: body,
            isConflictCopy: localTpl.isConflictCopy,
            createdAt: remoteMeta.createdAt,
            updatedAt: remoteMeta.updatedAt,
          });
          await upsertSyncState('syncthing', 'template', syncId, remoteHash, now, remoteMeta.relativePath);
          downloaded++;
        } else {
          await createConflictTemplateCopy(
            remoteMeta.name,
            remoteMeta.description,
            remoteMeta.defaultTitle,
            remoteMeta.collection,
            body,
            remoteMeta.updatedAt || now
          );
          await writeTextFile(root, remoteMeta.relativePath, localTpl.content);
          manifest.templates.set(syncId, {
            ...remoteMeta,
            name: localTpl.name,
            description: localTpl.description,
            defaultTitle: localTpl.defaultTitle,
            collection: localTpl.collection,
            updatedAt: now,
            contentHash: localHash,
            deviceId,
          });
          await upsertSyncState('syncthing', 'template', syncId, localHash, now, remoteMeta.relativePath);
          conflicts++;
        }
      }
    }

    // --- 4. Two-way Attachments ---
    if (includeAttachments) {
      onProgress('Syncing photo attachments…');
      const localAtts = await getAllAttachments();
      const localNames = new Map(localAtts.map((a) => [a.fileName, a]));
      const remoteAtts = new Map<string, ScannedFile>();
      for (const file of scanned.values()) {
        if (file.relativePath.startsWith('_attachments/') && !isConflictFileName(file.name)) {
          remoteAtts.set(file.name, file);
        }
      }

      for (const [name, att] of localNames) {
        if (remoteAtts.has(name)) continue;
        await writeBytesFile(root, `_attachments/${name}`, att.bytes);
        uploaded++;
      }
      for (const [name, rf] of remoteAtts) {
        if (localNames.has(name)) continue;
        const safe = sanitizeAttachmentFileName(name);
        if (!safe || tombstones.has(`attachment:${safe}`)) continue;
        const bytes = await (await rf.handle.getFile()).arrayBuffer();
        const saved = await saveAttachment(
          {
            fileName: safe,
            mimeType: mimeForFileName(safe),
            bytes,
            updatedAt: rf.lastModified || now,
          },
          false
        );
        if (saved) downloaded++;
      }
    }

    await writeTextFile(root, MANIFEST_FILE, encodeManifest(manifest, now));
    await pruneOldTombstones();

    return {
      target: 'syncthing',
      timestampMs: now,
      uploaded,
      downloaded,
      deleted,
      conflictsCreated: conflicts,
      skipped,
    };
  } catch (err) {
    return emptyFail(err instanceof Error ? err.message : 'Syncthing folder sync failed.');
  }
}
