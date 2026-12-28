import {
  collection,
  doc,
  getDocs,
  serverTimestamp,
  setDoc,
  updateDoc,
  type DocumentReference,
} from 'firebase/firestore';
import { getCurrentUser, getFirebaseDb } from './firebase';
import {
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
  getSyncStatesForTarget,
  pruneOldTombstones,
  saveAttachment,
  upsertNote,
  upsertSyncState,
  upsertTemplate,
} from './db';
import {
  firestoreFileKey,
  isSafeFirestoreId,
  MAX_CHUNK_COUNT,
  MAX_TOTAL_BYTES,
  mimeForFileName,
  noteHash,
  reassembleFromBase64Chunks,
  sanitizeAttachmentFileName,
  sha256HexBytes,
  splitToBase64Chunks,
  templateHash,
  threeWayMerge,
} from './syncCodec';
import type { SyncRunSummary } from './types';

export const OFFLINE_MARKER = '__WAITING_FOR_NETWORK__';

interface RemoteNote {
  syncId: string;
  title: string;
  collection: string;
  content: string;
  contentHash: string;
  pinned: boolean;
  deleted: boolean;
  clientCreatedAt: number;
  clientUpdatedAt: number;
}

interface RemoteTemplate {
  syncId: string;
  name: string;
  description: string;
  defaultTitle: string;
  collection: string;
  content: string;
  contentHash: string;
  deleted: boolean;
  clientCreatedAt: number;
  clientUpdatedAt: number;
}

interface RemoteAttachment {
  fileKey: string;
  fileName: string;
  mimeType: string;
  byteSize: number;
  chunkCount: number;
  contentHash: string;
  deleted: boolean;
  clientUpdatedAt: number;
}

function asString(v: unknown, fallback = ''): string {
  return typeof v === 'string' ? v : fallback;
}

function asNumber(v: unknown, fallback = 1): number {
  return typeof v === 'number' && Number.isFinite(v) ? v : fallback;
}

function asBool(v: unknown, fallback = false): boolean {
  return typeof v === 'boolean' ? v : fallback;
}

async function writeNoteDoc(
  docRef: DocumentReference,
  existsRemotely: boolean,
  payload: {
    title: string;
    collection: string;
    content: string;
    contentHash: string;
    pinned: boolean;
    deleted: boolean;
    clientCreatedAt: number;
    clientUpdatedAt: number;
    deviceId: string;
  }
) {
  if (existsRemotely) {
    await updateDoc(docRef, {
      ...payload,
      updatedAt: serverTimestamp(),
    });
  } else {
    await setDoc(docRef, {
      ...payload,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  }
}

async function writeTemplateDoc(
  docRef: DocumentReference,
  existsRemotely: boolean,
  payload: {
    name: string;
    description: string;
    defaultTitle: string;
    collection: string;
    content: string;
    contentHash: string;
    deleted: boolean;
    clientCreatedAt: number;
    clientUpdatedAt: number;
    deviceId: string;
  }
) {
  if (existsRemotely) {
    await updateDoc(docRef, {
      ...payload,
      updatedAt: serverTimestamp(),
    });
  } else {
    await setDoc(docRef, {
      ...payload,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  }
}

async function writeAttachmentMetaDoc(
  docRef: DocumentReference,
  existsRemotely: boolean,
  payload: {
    fileName: string;
    mimeType: string;
    byteSize: number;
    chunkCount: number;
    contentHash: string;
    deleted: boolean;
    clientUpdatedAt: number;
    deviceId: string;
  }
) {
  if (existsRemotely) {
    await updateDoc(docRef, {
      ...payload,
      updatedAt: serverTimestamp(),
    });
  } else {
    await setDoc(docRef, {
      ...payload,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  }
}

export async function runCloudBackupSync(
  includePhotos: boolean,
  onProgress: (text: string) => void = () => {}
): Promise<SyncRunSummary> {
  const db = getFirebaseDb();
  const user = getCurrentUser();
  if (!db || !user?.uid) {
    return {
      target: 'cloud',
      timestampMs: Date.now(),
      uploaded: 0,
      downloaded: 0,
      deleted: 0,
      conflictsCreated: 0,
      skipped: 0,
      errorMessage: 'Sign in with Google before running Cloud Backup.',
    };
  }
  if (!navigator.onLine) {
    return {
      target: 'cloud',
      timestampMs: Date.now(),
      uploaded: 0,
      downloaded: 0,
      deleted: 0,
      conflictsCreated: 0,
      skipped: 0,
      errorMessage: OFFLINE_MARKER,
    };
  }

  let uploaded = 0;
  let downloaded = 0;
  let deleted = 0;
  let conflicts = 0;
  let skipped = 0;
  const now = Date.now();
  const uid = user.uid;

  try {
    const prefs = await getPreferences();
    const deviceId = prefs.deviceId;
    const syncStates = await getSyncStatesForTarget('cloud');
    const tombstones = await getAllTombstones();
    const userRef = doc(db, 'users', uid);

    // --- 1. Notes ---
    onProgress('Syncing notes with cloud…');
    const remoteNotesSnap = await getDocs(collection(userRef, 'notes'));
    const remoteNotes = new Map<string, RemoteNote>();
    remoteNotesSnap.forEach((d) => {
      const data = d.data();
      remoteNotes.set(d.id, {
        syncId: d.id,
        title: asString(data.title, 'Untitled Note') || 'Untitled Note',
        collection: asString(data.collection, 'Inbox') || 'Inbox',
        content: asString(data.content, ''),
        contentHash: asString(data.contentHash, ''),
        pinned: asBool(data.pinned, false),
        deleted: asBool(data.deleted, false),
        clientCreatedAt: asNumber(data.clientCreatedAt, 1),
        clientUpdatedAt: asNumber(data.clientUpdatedAt, 1),
      });
    });

    const localNotesList = await getAllNotes();
    const localNotes = new Map(localNotesList.map((n) => [n.syncId, n]));
    const allNoteIds = new Set([...localNotes.keys(), ...remoteNotes.keys()]);

    for (const syncId of allNoteIds) {
      if (!isSafeFirestoreId(syncId)) continue;
      const localNote = localNotes.get(syncId);
      const localHash = localNote
        ? await noteHash(localNote.title, localNote.collection, localNote.content, localNote.isPinned)
        : null;
      const remote = remoteNotes.get(syncId);
      const tomb = tombstones.get(`note:${syncId}`);
      const base = syncStates.get(`note:${syncId}`);
      const docRef = doc(userRef, 'notes', syncId);

      if (tomb && !localNote) {
        if (remote && !remote.deleted && tomb.deletedAt >= remote.clientUpdatedAt) {
          await writeNoteDoc(docRef, true, {
            title: remote.title.slice(0, 300),
            collection: remote.collection.slice(0, 120) || 'Inbox',
            content: '',
            contentHash: 'deleted',
            pinned: false,
            deleted: true,
            clientCreatedAt: remote.clientCreatedAt,
            clientUpdatedAt: tomb.deletedAt,
            deviceId,
          });
          await deleteSyncState('cloud', 'note', syncId);
          deleted++;
        } else if (remote && !remote.deleted && remote.clientUpdatedAt > tomb.deletedAt) {
          await upsertNote({
            syncId,
            title: remote.title,
            collection: remote.collection,
            content: remote.content,
            isPinned: remote.pinned,
            isConflictCopy: false,
            createdAt: remote.clientCreatedAt,
            updatedAt: remote.clientUpdatedAt,
          });
          const h = await noteHash(remote.title, remote.collection, remote.content, remote.pinned);
          await upsertSyncState('cloud', 'note', syncId, h, now);
          downloaded++;
        }
        continue;
      }

      if (remote?.deleted && !localNote) continue;

      if (remote?.deleted && localNote && localHash) {
        const localUnchanged = base && base.lastSyncedHash === localHash;
        if (localUnchanged) {
          await deleteNoteSilently(syncId, remote.clientUpdatedAt);
          await deleteSyncState('cloud', 'note', syncId);
          deleted++;
          continue;
        }
      }

      if (localNote && localHash && (!remote || remote.deleted)) {
        await writeNoteDoc(docRef, Boolean(remote), {
          title: localNote.title.slice(0, 300),
          collection: localNote.collection.slice(0, 120) || 'Inbox',
          content: localNote.content.slice(0, 500_000),
          contentHash: localHash,
          pinned: localNote.isPinned,
          deleted: false,
          clientCreatedAt: Math.max(1, localNote.createdAt),
          clientUpdatedAt: Math.max(1, localNote.updatedAt),
          deviceId,
        });
        await upsertSyncState('cloud', 'note', syncId, localHash, now);
        uploaded++;
      } else if (!localNote && remote && !remote.deleted) {
        await upsertNote({
          syncId,
          title: remote.title,
          collection: remote.collection,
          content: remote.content,
          isPinned: remote.pinned,
          isConflictCopy: false,
          createdAt: remote.clientCreatedAt,
          updatedAt: remote.clientUpdatedAt,
        });
        const h = await noteHash(remote.title, remote.collection, remote.content, remote.pinned);
        await upsertSyncState('cloud', 'note', syncId, h, now);
        downloaded++;
      } else if (localNote && localHash && remote && !remote.deleted) {
        const remoteHash =
          remote.contentHash ||
          (await noteHash(remote.title, remote.collection, remote.content, remote.pinned));
        const action = threeWayMerge(localHash, remoteHash, base?.lastSyncedHash);
        if (action === 'no_op') {
          if (base?.lastSyncedHash !== localHash) {
            await upsertSyncState('cloud', 'note', syncId, localHash, now);
          }
          skipped++;
        } else if (action === 'push_local') {
          await writeNoteDoc(docRef, true, {
            title: localNote.title.slice(0, 300),
            collection: localNote.collection.slice(0, 120) || 'Inbox',
            content: localNote.content.slice(0, 500_000),
            contentHash: localHash,
            pinned: localNote.isPinned,
            deleted: false,
            clientCreatedAt: Math.max(1, localNote.createdAt),
            clientUpdatedAt: Math.max(1, localNote.updatedAt),
            deviceId,
          });
          await upsertSyncState('cloud', 'note', syncId, localHash, now);
          uploaded++;
        } else if (action === 'pull_remote') {
          await upsertNote({
            syncId,
            title: remote.title,
            collection: remote.collection,
            content: remote.content,
            isPinned: remote.pinned,
            isConflictCopy: localNote.isConflictCopy,
            createdAt: remote.clientCreatedAt,
            updatedAt: remote.clientUpdatedAt,
          });
          await upsertSyncState('cloud', 'note', syncId, remoteHash, now);
          downloaded++;
        } else {
          await createConflictNoteCopy(
            remote.title,
            remote.collection,
            remote.content,
            remote.pinned,
            remote.clientUpdatedAt > 0 ? remote.clientUpdatedAt : now
          );
          await writeNoteDoc(docRef, true, {
            title: localNote.title.slice(0, 300),
            collection: localNote.collection.slice(0, 120) || 'Inbox',
            content: localNote.content.slice(0, 500_000),
            contentHash: localHash,
            pinned: localNote.isPinned,
            deleted: false,
            clientCreatedAt: Math.max(1, localNote.createdAt),
            clientUpdatedAt: now,
            deviceId,
          });
          await upsertSyncState('cloud', 'note', syncId, localHash, now);
          conflicts++;
        }
      }
    }

    // --- 2. Templates ---
    onProgress('Syncing custom templates…');
    const remoteTplsSnap = await getDocs(collection(userRef, 'templates'));
    const remoteTpls = new Map<string, RemoteTemplate>();
    remoteTplsSnap.forEach((d) => {
      const data = d.data();
      remoteTpls.set(d.id, {
        syncId: d.id,
        name: asString(data.name, 'Template') || 'Template',
        description: asString(data.description, ''),
        defaultTitle: asString(data.defaultTitle, 'Untitled Note') || 'Untitled Note',
        collection: asString(data.collection, 'Inbox') || 'Inbox',
        content: asString(data.content, ''),
        contentHash: asString(data.contentHash, ''),
        deleted: asBool(data.deleted, false),
        clientCreatedAt: asNumber(data.clientCreatedAt, 1),
        clientUpdatedAt: asNumber(data.clientUpdatedAt, 1),
      });
    });

    const localTplsList = await getAllTemplates();
    const localTpls = new Map(localTplsList.map((t) => [t.syncId, t]));
    const allTplIds = new Set([...localTpls.keys(), ...remoteTpls.keys()]);

    for (const syncId of allTplIds) {
      if (!isSafeFirestoreId(syncId)) continue;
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
      const remote = remoteTpls.get(syncId);
      const tomb = tombstones.get(`template:${syncId}`);
      const base = syncStates.get(`template:${syncId}`);
      const docRef = doc(userRef, 'templates', syncId);

      if (tomb && !localTpl) {
        if (remote && !remote.deleted && tomb.deletedAt >= remote.clientUpdatedAt) {
          await writeTemplateDoc(docRef, true, {
            name: remote.name.slice(0, 160) || 'Template',
            description: '',
            defaultTitle: remote.defaultTitle.slice(0, 200),
            collection: remote.collection.slice(0, 120) || 'Inbox',
            content: '',
            contentHash: 'deleted',
            deleted: true,
            clientCreatedAt: remote.clientCreatedAt,
            clientUpdatedAt: tomb.deletedAt,
            deviceId,
          });
          await deleteSyncState('cloud', 'template', syncId);
          deleted++;
        }
        continue;
      }

      if (remote?.deleted && !localTpl) continue;
      if (remote?.deleted && localTpl && base?.lastSyncedHash === localHash) {
        await deleteTemplateWithTombstone(syncId, remote.clientUpdatedAt);
        await deleteSyncState('cloud', 'template', syncId);
        deleted++;
        continue;
      }

      if (localTpl && localHash && (!remote || remote.deleted)) {
        await writeTemplateDoc(docRef, Boolean(remote), {
          name: localTpl.name.slice(0, 160) || 'Template',
          description: localTpl.description.slice(0, 500),
          defaultTitle: localTpl.defaultTitle.slice(0, 200),
          collection: localTpl.collection.slice(0, 120) || 'Inbox',
          content: localTpl.content.slice(0, 200_000),
          contentHash: localHash,
          deleted: false,
          clientCreatedAt: Math.max(1, localTpl.createdAt),
          clientUpdatedAt: Math.max(1, localTpl.updatedAt),
          deviceId,
        });
        await upsertSyncState('cloud', 'template', syncId, localHash, now);
        uploaded++;
      } else if (!localTpl && remote && !remote.deleted) {
        await upsertTemplate({
          syncId,
          name: remote.name,
          description: remote.description,
          defaultTitle: remote.defaultTitle,
          collection: remote.collection,
          content: remote.content,
          isConflictCopy: false,
          createdAt: remote.clientCreatedAt,
          updatedAt: remote.clientUpdatedAt,
        });
        const h = await templateHash(
          remote.name,
          remote.description,
          remote.defaultTitle,
          remote.collection,
          remote.content
        );
        await upsertSyncState('cloud', 'template', syncId, h, now);
        downloaded++;
      } else if (localTpl && localHash && remote && !remote.deleted) {
        const remoteHash =
          remote.contentHash ||
          (await templateHash(
            remote.name,
            remote.description,
            remote.defaultTitle,
            remote.collection,
            remote.content
          ));
        const action = threeWayMerge(localHash, remoteHash, base?.lastSyncedHash);
        if (action === 'no_op') {
          skipped++;
        } else if (action === 'push_local') {
          await writeTemplateDoc(docRef, true, {
            name: localTpl.name.slice(0, 160) || 'Template',
            description: localTpl.description.slice(0, 500),
            defaultTitle: localTpl.defaultTitle.slice(0, 200),
            collection: localTpl.collection.slice(0, 120) || 'Inbox',
            content: localTpl.content.slice(0, 200_000),
            contentHash: localHash,
            deleted: false,
            clientCreatedAt: Math.max(1, localTpl.createdAt),
            clientUpdatedAt: Math.max(1, localTpl.updatedAt),
            deviceId,
          });
          await upsertSyncState('cloud', 'template', syncId, localHash, now);
          uploaded++;
        } else if (action === 'pull_remote') {
          await upsertTemplate({
            syncId,
            name: remote.name,
            description: remote.description,
            defaultTitle: remote.defaultTitle,
            collection: remote.collection,
            content: remote.content,
            isConflictCopy: localTpl.isConflictCopy,
            createdAt: remote.clientCreatedAt,
            updatedAt: remote.clientUpdatedAt,
          });
          await upsertSyncState('cloud', 'template', syncId, remoteHash, now);
          downloaded++;
        } else {
          await createConflictTemplateCopy(
            remote.name,
            remote.description,
            remote.defaultTitle,
            remote.collection,
            remote.content,
            remote.clientUpdatedAt > 0 ? remote.clientUpdatedAt : now
          );
          await writeTemplateDoc(docRef, true, {
            name: localTpl.name.slice(0, 160) || 'Template',
            description: localTpl.description.slice(0, 500),
            defaultTitle: localTpl.defaultTitle.slice(0, 200),
            collection: localTpl.collection.slice(0, 120) || 'Inbox',
            content: localTpl.content.slice(0, 200_000),
            contentHash: localHash,
            deleted: false,
            clientCreatedAt: Math.max(1, localTpl.createdAt),
            clientUpdatedAt: now,
            deviceId,
          });
          await upsertSyncState('cloud', 'template', syncId, localHash, now);
          conflicts++;
        }
      }
    }

    // --- 3. Compressed Chunked Photo Attachments ---
    if (includePhotos) {
      onProgress('Syncing compressed photo chunks…');
      const remoteAttSnap = await getDocs(collection(userRef, 'attachments'));
      const remoteAtts = new Map<string, RemoteAttachment>();
      remoteAttSnap.forEach((d) => {
        const data = d.data();
        remoteAtts.set(d.id, {
          fileKey: d.id,
          fileName: asString(data.fileName, ''),
          mimeType: asString(data.mimeType, 'image/jpeg') || 'image/jpeg',
          byteSize: asNumber(data.byteSize, 0),
          chunkCount: asNumber(data.chunkCount, 0),
          contentHash: asString(data.contentHash, ''),
          deleted: asBool(data.deleted, false),
          clientUpdatedAt: asNumber(data.clientUpdatedAt, 1),
        });
      });

      const localAtts = await getAllAttachments();
      const localByKey = new Map<string, typeof localAtts[number]>();
      for (const att of localAtts) {
        const key = await firestoreFileKey(att.fileName);
        localByKey.set(key, att);
      }

      // Upload missing local attachments
      for (const [fileKey, att] of localByKey) {
        const existingRemote = remoteAtts.get(fileKey);
        if (existingRemote && !existingRemote.deleted) continue;
        const bytes = new Uint8Array(att.bytes);
        if (bytes.byteLength === 0 || bytes.byteLength > MAX_TOTAL_BYTES) {
          skipped++;
          continue;
        }
        const chunks = splitToBase64Chunks(bytes);
        const hash = await sha256HexBytes(bytes);
        const metaRef = doc(userRef, 'attachments', fileKey);

        for (let idx = 0; idx < chunks.length; idx++) {
          const chunkRef = doc(metaRef, 'chunks', String(idx));
          await setDoc(chunkRef, {
            index: idx,
            dataBase64: chunks[idx],
            contentHash: hash,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
        }

        await writeAttachmentMetaDoc(metaRef, Boolean(existingRemote), {
          fileName: att.fileName.slice(0, 200),
          mimeType: att.mimeType || mimeForFileName(att.fileName),
          byteSize: bytes.byteLength,
          chunkCount: chunks.length,
          contentHash: hash,
          deleted: false,
          clientUpdatedAt: Math.max(1, att.updatedAt),
          deviceId,
        });
        await upsertSyncState('cloud', 'attachment', att.fileName, hash, now);
        uploaded++;
      }

      // Download missing remote attachments
      for (const [fileKey, remote] of remoteAtts) {
        if (remote.deleted || localByKey.has(fileKey)) continue;
        const safeName = sanitizeAttachmentFileName(remote.fileName);
        if (!safeName) continue;
        if (tombstones.has(`attachment:${safeName}`)) continue;
        if (remote.chunkCount <= 0 || remote.chunkCount > MAX_CHUNK_COUNT) continue;

        const metaRef = doc(userRef, 'attachments', fileKey);
        const chunksSnap = await getDocs(collection(metaRef, 'chunks'));
        const pairs: Array<{ idx: number; b64: string }> = [];
        chunksSnap.forEach((d) => {
          const data = d.data();
          if (typeof data.index === 'number' && typeof data.dataBase64 === 'string') {
            pairs.push({ idx: data.index, b64: data.dataBase64 });
          }
        });
        pairs.sort((a, b) => a.idx - b.idx);
        if (pairs.length !== remote.chunkCount) continue;

        const combined = await reassembleFromBase64Chunks(
          pairs.map((p) => p.b64),
          remote.contentHash
        );
        if (!combined) continue;
        const ab = combined.buffer.slice(
          combined.byteOffset,
          combined.byteOffset + combined.byteLength
        ) as ArrayBuffer;
        const saved = await saveAttachment(
          {
            fileName: safeName,
            mimeType: remote.mimeType || mimeForFileName(safeName),
            bytes: ab,
            updatedAt: remote.clientUpdatedAt || now,
          },
          false
        );
        if (saved) {
          await upsertSyncState('cloud', 'attachment', safeName, remote.contentHash, now);
          downloaded++;
        }
      }
    }

    await pruneOldTombstones();
    return {
      target: 'cloud',
      timestampMs: now,
      uploaded,
      downloaded,
      deleted,
      conflictsCreated: conflicts,
      skipped,
    };
  } catch (err) {
    const raw = err instanceof Error ? err.message : 'Cloud backup failed.';
    let message = raw;
    if (/quota exceeded/i.test(raw)) {
      message = 'Daily cloud quota exceeded. Try again tomorrow.';
    } else if (/permission[-_ ]?denied/i.test(raw)) {
      message = 'Cloud access denied. Please sign in again.';
    } else if (/unavailable|offline/i.test(raw)) {
      message = OFFLINE_MARKER;
    }
    return {
      target: 'cloud',
      timestampMs: now,
      uploaded,
      downloaded,
      deleted,
      conflictsCreated: conflicts,
      skipped,
      errorMessage: message,
    };
  }
}
