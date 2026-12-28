export type SyncTarget = 'cloud' | 'syncthing';
export type SyncEntityType = 'note' | 'template' | 'attachment';

export type SyncPhase =
  | 'idle'
  | 'syncing'
  | 'up_to_date'
  | 'waiting_offline'
  | 'conflict'
  | 'error';

export type MergeAction = 'no_op' | 'push_local' | 'pull_remote' | 'conflict_keep_both';

export type ViewId = 'library' | 'index' | 'tasks' | 'templates' | 'graph' | 'search' | 'settings';
export type EditorMode = 'split' | 'edit' | 'preview';
export type ThemeMode = 'system' | 'light' | 'dark';
export type ConflictPolicy = 'skip' | 'keep_both' | 'replace';

export interface NoteRecord {
  syncId: string;
  title: string;
  collection: string;
  content: string;
  isPinned: boolean;
  isConflictCopy: boolean;
  createdAt: number;
  updatedAt: number;
}

export interface TemplateRecord {
  syncId: string;
  name: string;
  description: string;
  defaultTitle: string;
  collection: string;
  content: string;
  isConflictCopy: boolean;
  createdAt: number;
  updatedAt: number;
}

export interface AttachmentRecord {
  fileName: string;
  mimeType: string;
  bytes: ArrayBuffer;
  updatedAt: number;
}

export interface SyncStateRecord {
  key: string; // `${target}:${entityType}:${syncId}`
  target: SyncTarget;
  entityType: SyncEntityType;
  syncId: string;
  lastSyncedHash: string;
  lastSyncedAt: number;
  remotePath?: string;
}

export interface SyncTombstoneRecord {
  key: string; // `${entityType}:${syncId}`
  entityType: SyncEntityType;
  syncId: string;
  deletedAt: number;
}

export interface SyncRunSummary {
  target: SyncTarget;
  timestampMs: number;
  uploaded: number;
  downloaded: number;
  deleted: number;
  conflictsCreated: number;
  skipped: number;
  errorMessage?: string;
}

export interface SyncTargetState {
  phase: SyncPhase;
  statusText: string;
  lastSummary: SyncRunSummary | null;
  pendingConflicts: number;
}

export interface AppPreferences {
  themeMode: ThemeMode;
  deviceId: string;
  includePhotosCloud: boolean;
  includeAttachmentsSyncthing: boolean;
  syncthingFolderName: string;
  autoSyncOnOpenAndSave: boolean;
  lastCloudSyncAt: number;
  lastSyncthingSyncAt: number;
}

export function formatSyncSummary(summary: SyncRunSummary): string {
  if (summary.errorMessage) return summary.errorMessage;
  const parts: string[] = [];
  if (summary.uploaded > 0) parts.push(`↑${summary.uploaded} sent`);
  if (summary.downloaded > 0) parts.push(`↓${summary.downloaded} received`);
  if (summary.deleted > 0) parts.push(`${summary.deleted} removed`);
  if (summary.conflictsCreated > 0) {
    parts.push(
      `${summary.conflictsCreated} ${summary.conflictsCreated === 1 ? 'conflict kept' : 'conflicts kept'}`
    );
  }
  return parts.length === 0 ? 'Everything up to date' : parts.join(' · ');
}
