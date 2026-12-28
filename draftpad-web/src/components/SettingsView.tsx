import { useRef } from 'react';
import {
  ArchiveRestore,
  Cloud,
  Download,
  FolderSync,
  LogOut,
  Monitor,
  Moon,
  RefreshCw,
  ShieldCheck,
  Sun,
} from 'lucide-react';
import type { User } from 'firebase/auth';
import { databaseId, isFirebaseConfigured, projectId } from '../lib/firebase';
import { isFileSystemAccessSupported } from '../lib/syncthingSync';
import type { AppPreferences, SyncTargetState, ThemeMode } from '../lib/types';
import { formatSyncSummary } from '../lib/types';

interface SettingsViewProps {
  prefs: AppPreferences;
  user: User | null;
  cloudState: SyncTargetState;
  syncthingState: SyncTargetState;
  persistedStorage: boolean | null;
  onUpdatePrefs: (patch: Partial<AppPreferences>) => void;
  onSignIn: () => void;
  onSignOut: () => void;
  onSyncCloud: () => void;
  onLinkSyncthing: () => void;
  onUnlinkSyncthing: () => void;
  onSyncSyncthing: () => void;
  onExportVaultZip: () => void;
  onPickVaultZip: (file: File) => void;
}

export function SettingsView({
  prefs,
  user,
  cloudState,
  syncthingState,
  persistedStorage,
  onUpdatePrefs,
  onSignIn,
  onSignOut,
  onSyncCloud,
  onLinkSyncthing,
  onUnlinkSyncthing,
  onSyncSyncthing,
  onExportVaultZip,
  onPickVaultZip,
}: SettingsViewProps) {
  const fileRef = useRef<HTMLInputElement>(null);
  const fsaSupported = isFileSystemAccessSupported();

  const fmtTime = (ms: number) =>
    ms > 0 ? new Date(ms).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' }) : 'Never';

  return (
    <div className="mx-auto max-w-3xl space-y-6 p-6 pb-16">
      <div>
        <h1 className="font-display text-3xl font-semibold text-ink-text">Settings</h1>
        <p className="mt-1 text-sm text-ink-subtle">
          Manage Cloud Backup, Syncthing folder sync, Vault backups, and appearance.
        </p>
      </div>

      {/* Cloud Backup Card */}
      <section className="rounded-2xl border border-paper-outline-soft bg-paper-surface p-5 shadow-sm">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="flex items-start gap-3">
            <div className="rounded-xl bg-ink-primary-soft p-2.5 text-ink-primary">
              <Cloud className="h-5 w-5" />
            </div>
            <div>
              <h2 className="font-display text-xl font-semibold text-ink-text">Cloud Backup</h2>
              <p className="mt-0.5 text-xs text-ink-subtle">
                {isFirebaseConfigured
                  ? `Syncs privately with Draftpad Android via Firebase (${projectId} · ${databaseId})`
                  : 'Syncs privately with Draftpad Android via your Firebase project'}
              </p>
            </div>
          </div>

          {user ? (
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={onSyncCloud}
                disabled={cloudState.phase === 'syncing'}
                className="inline-flex items-center gap-1.5 rounded-xl bg-ink-primary px-3.5 py-2 text-xs font-semibold text-ink-on-primary transition hover:opacity-90 disabled:opacity-50"
              >
                <RefreshCw
                  className={`h-3.5 w-3.5 ${cloudState.phase === 'syncing' ? 'animate-spin' : ''}`}
                />
                Sync Now
              </button>
              <button
                type="button"
                onClick={onSignOut}
                className="inline-flex items-center gap-1.5 rounded-xl border border-paper-outline-soft px-3 py-2 text-xs font-medium text-ink-text hover:bg-paper-surface-mid"
              >
                <LogOut className="h-3.5 w-3.5" />
                Sign out
              </button>
            </div>
          ) : (
            <button
              type="button"
              disabled={!isFirebaseConfigured}
              onClick={onSignIn}
              className="rounded-xl bg-ink-primary px-4 py-2 text-xs font-semibold text-ink-on-primary transition hover:opacity-90 disabled:opacity-40"
            >
              Sign in with Google
            </button>
          )}
        </div>

        {!isFirebaseConfigured && (
          <div className="mt-4 rounded-xl border border-ink-accent/30 bg-ink-accent-soft/50 px-3.5 py-2.5 text-xs text-ink-on-accent-soft">
            Add your Firebase Web App config in <code className="font-mono">.env.local</code> (see{' '}
            <code className="font-mono">.env.example</code>) to enable Google Sign-In and Cloud Backup.
          </div>
        )}

        {user && (
          <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-xl bg-paper-surface-low px-3.5 py-2.5 text-xs">
            <div>
              <span className="font-medium text-ink-text">{user.email}</span>
              <span className="ml-2 text-ink-subtle">Last synced: {fmtTime(prefs.lastCloudSyncAt)}</span>
            </div>
            {cloudState.lastSummary && (
              <span className="font-medium text-ink-primary">
                {formatSyncSummary(cloudState.lastSummary)}
              </span>
            )}
          </div>
        )}

        <label className="mt-4 flex cursor-pointer items-center justify-between border-t border-paper-outline-soft pt-3.5 text-sm">
          <span className="text-ink-text">Include compressed photo chunks in Cloud Backup</span>
          <input
            type="checkbox"
            checked={prefs.includePhotosCloud}
            onChange={(e) => onUpdatePrefs({ includePhotosCloud: e.target.checked })}
            className="h-4 w-4 accent-[#1E5255]"
          />
        </label>
      </section>

      {/* Syncthing Folder Sync Card */}
      <section className="rounded-2xl border border-paper-outline-soft bg-paper-surface p-5 shadow-sm">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="flex items-start gap-3">
            <div className="rounded-xl bg-paper-surface-mid p-2.5 text-ink-secondary">
              <FolderSync className="h-5 w-5" />
            </div>
            <div>
              <h2 className="font-display text-xl font-semibold text-ink-text">Syncthing Folder Sync</h2>
              <p className="mt-0.5 text-xs text-ink-subtle">
                Two-way Markdown mirror compatible with Draftpad Android’s Syncthing folder layout.
              </p>
            </div>
          </div>

          {fsaSupported && (
            <div className="flex items-center gap-2">
              {prefs.syncthingFolderName ? (
                <>
                  <button
                    type="button"
                    onClick={onSyncSyncthing}
                    disabled={syncthingState.phase === 'syncing'}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-ink-primary px-3.5 py-2 text-xs font-semibold text-ink-on-primary transition hover:opacity-90 disabled:opacity-50"
                  >
                    <RefreshCw
                      className={`h-3.5 w-3.5 ${syncthingState.phase === 'syncing' ? 'animate-spin' : ''}`}
                    />
                    Sync Folder
                  </button>
                  <button
                    type="button"
                    onClick={onUnlinkSyncthing}
                    className="rounded-xl border border-paper-outline-soft px-3 py-2 text-xs font-medium text-ink-text hover:bg-paper-surface-mid"
                  >
                    Disconnect
                  </button>
                </>
              ) : (
                <button
                  type="button"
                  onClick={onLinkSyncthing}
                  className="rounded-xl bg-ink-primary px-4 py-2 text-xs font-semibold text-ink-on-primary transition hover:opacity-90"
                >
                  Link Syncthing Folder
                </button>
              )}
            </div>
          )}
        </div>

        {!fsaSupported && (
          <p className="mt-4 rounded-xl bg-paper-surface-low px-3.5 py-2.5 text-xs text-ink-subtle">
            This browser (Firefox or Safari) blocks writable local folder access. Use{' '}
            <strong className="text-ink-text">Cloud Backup</strong> above or{' '}
            <strong className="text-ink-text">Vault .zip</strong> import/export below, or open Draftpad Web
            in Chrome, Edge, or Brave for direct Syncthing folder sync.
          </p>
        )}

        {fsaSupported && prefs.syncthingFolderName && (
          <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-xl bg-paper-surface-low px-3.5 py-2.5 text-xs">
            <div>
              <span className="font-medium text-ink-text">{prefs.syncthingFolderName}</span>
              <span className="ml-2 text-ink-subtle">
                Last synced: {fmtTime(prefs.lastSyncthingSyncAt)}
              </span>
            </div>
            {syncthingState.lastSummary && (
              <span className="font-medium text-ink-primary">
                {formatSyncSummary(syncthingState.lastSummary)}
              </span>
            )}
          </div>
        )}

        {fsaSupported && (
          <label className="mt-4 flex cursor-pointer items-center justify-between border-t border-paper-outline-soft pt-3.5 text-sm">
            <span className="text-ink-text">Include photo attachments in Syncthing folder</span>
            <input
              type="checkbox"
              checked={prefs.includeAttachmentsSyncthing}
              onChange={(e) => onUpdatePrefs({ includeAttachmentsSyncthing: e.target.checked })}
              className="h-4 w-4 accent-[#1E5255]"
            />
          </label>
        )}
      </section>

      {/* Vault ZIP Backup Card */}
      <section className="rounded-2xl border border-paper-outline-soft bg-paper-surface p-5 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h2 className="font-display text-xl font-semibold text-ink-text">Vault Backup (.zip)</h2>
            <p className="mt-0.5 text-xs text-ink-subtle">
              Export or restore Vault v2 archives containing notes, templates, and photo attachments.
            </p>
          </div>
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onExportVaultZip}
              className="inline-flex items-center gap-1.5 rounded-xl border border-paper-outline-soft px-3.5 py-2 text-xs font-semibold text-ink-text hover:bg-paper-surface-mid"
            >
              <Download className="h-3.5 w-3.5" />
              Export .zip
            </button>
            <button
              type="button"
              onClick={() => fileRef.current?.click()}
              className="inline-flex items-center gap-1.5 rounded-xl bg-ink-primary px-3.5 py-2 text-xs font-semibold text-ink-on-primary hover:opacity-90"
            >
              <ArchiveRestore className="h-3.5 w-3.5" />
              Restore .zip
            </button>
            <input
              ref={fileRef}
              type="file"
              accept=".zip"
              className="hidden"
              onChange={(e) => {
                const file = e.target.files?.[0];
                if (file) onPickVaultZip(file);
                e.target.value = '';
              }}
            />
          </div>
        </div>
      </section>

      {/* Appearance & Storage */}
      <section className="rounded-2xl border border-paper-outline-soft bg-paper-surface p-5 shadow-sm">
        <h2 className="font-display text-xl font-semibold text-ink-text">Appearance & Storage</h2>
        <div className="mt-3 flex flex-wrap gap-2">
          {(
            [
              ['system', 'System', Monitor],
              ['light', 'Paper (Light)', Sun],
              ['dark', 'Slate Studio (Dark)', Moon],
            ] as Array<[ThemeMode, string, typeof Sun]>
          ).map(([mode, label, Icon]) => {
            const active = prefs.themeMode === mode;
            return (
              <button
                key={mode}
                type="button"
                onClick={() => onUpdatePrefs({ themeMode: mode })}
                className={`inline-flex items-center gap-2 rounded-xl border px-3.5 py-2 text-xs font-semibold transition ${
                  active
                    ? 'border-ink-primary bg-ink-primary-soft text-ink-on-primary-soft'
                    : 'border-paper-outline-soft text-ink-text hover:bg-paper-surface-mid'
                }`}
              >
                <Icon className="h-3.5 w-3.5" />
                {label}
              </button>
            );
          })}
        </div>

        <label className="mt-4 flex cursor-pointer items-center justify-between border-t border-paper-outline-soft pt-3.5 text-sm">
          <span className="text-ink-text">Auto-sync on open & after edits</span>
          <input
            type="checkbox"
            checked={prefs.autoSyncOnOpenAndSave}
            onChange={(e) => onUpdatePrefs({ autoSyncOnOpenAndSave: e.target.checked })}
            className="h-4 w-4 accent-[#1E5255]"
          />
        </label>

        <div className="mt-3 flex items-center gap-2 text-xs text-ink-subtle">
          <ShieldCheck className="h-4 w-4 text-ink-primary" />
          <span>
            Offline browser storage:{' '}
            {persistedStorage === true
              ? 'Persistent (protected from automatic cleanup)'
              : persistedStorage === false
                ? 'Standard browser storage'
                : 'Checking…'}
          </span>
        </div>
      </section>
    </div>
  );
}
