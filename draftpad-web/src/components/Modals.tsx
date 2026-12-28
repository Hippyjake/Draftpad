import { useEffect, useState } from 'react';
import {
  AlertTriangle,
  Cloud,
  FolderSync,
  RefreshCw,
  Search,
  Upload,
  X,
} from 'lucide-react';
import type {
  ConflictPolicy,
  NoteRecord,
  SyncTargetState,
  TemplateRecord,
} from '../lib/types';
import { formatSyncSummary } from '../lib/types';
import type { VaultZipPreview } from '../lib/vaultZip';

export function QuickSwitcherModal({
  open,
  notes,
  onClose,
  onSelectNote,
  onCreateNote,
}: {
  open: boolean;
  notes: NoteRecord[];
  onClose: () => void;
  onSelectNote: (syncId: string) => void;
  onCreateNote: (title: string) => void;
}) {
  const [query, setQuery] = useState('');

  useEffect(() => {
    if (open) setQuery('');
  }, [open]);

  if (!open) return null;

  const q = query.trim().toLowerCase();
  const filtered = q
    ? notes.filter(
        (n) =>
          n.title.toLowerCase().includes(q) ||
          n.collection.toLowerCase().includes(q) ||
          n.content.toLowerCase().includes(q)
      )
    : notes.slice(0, 8);

  return (
    <div
      className="fixed inset-0 z-50 flex items-start justify-center bg-black/40 px-4 pt-24 backdrop-blur-[2px]"
      onClick={onClose}
    >
      <div
        className="w-full max-w-xl overflow-hidden rounded-2xl border border-paper-outline-soft bg-paper-surface shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center gap-3 border-b border-paper-outline-soft px-4 py-3">
          <Search className="h-4 w-4 text-ink-subtle" />
          <input
            autoFocus
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Escape') onClose();
              if (e.key === 'Enter') {
                if (filtered.length > 0) {
                  onSelectNote(filtered[0].syncId);
                  onClose();
                } else if (query.trim()) {
                  onCreateNote(query.trim());
                  onClose();
                }
              }
            }}
            placeholder="Jump to a note, collection, or press Enter to create…"
            className="w-full bg-transparent text-sm text-ink-text outline-none placeholder:text-ink-subtle"
          />
          <kbd className="rounded bg-paper-surface-mid px-1.5 py-0.5 font-mono text-[10px] text-ink-subtle">
            ESC
          </kbd>
        </div>
        <div className="max-h-80 overflow-y-auto p-2">
          {filtered.map((n) => (
            <button
              key={n.syncId}
              type="button"
              onClick={() => {
                onSelectNote(n.syncId);
                onClose();
              }}
              className="flex w-full items-center justify-between rounded-xl px-3 py-2.5 text-left transition hover:bg-paper-surface-mid"
            >
              <div>
                <div className="text-sm font-medium text-ink-text">{n.title}</div>
                <div className="text-xs text-ink-subtle">{n.collection}</div>
              </div>
              {n.isConflictCopy && (
                <span className="rounded-full bg-ink-accent-soft px-2 py-0.5 text-[11px] font-medium text-ink-on-accent-soft">
                  Conflict
                </span>
              )}
            </button>
          ))}
          {filtered.length === 0 && query.trim() && (
            <button
              type="button"
              onClick={() => {
                onCreateNote(query.trim());
                onClose();
              }}
              className="flex w-full items-center gap-2 rounded-xl px-3 py-3 text-left text-sm font-medium text-ink-primary transition hover:bg-ink-primary-soft/50"
            >
              Create note “{query.trim()}”
            </button>
          )}
        </div>
      </div>
    </div>
  );
}

export function QuickSyncDrawer({
  open,
  onClose,
  cloudState,
  syncthingState,
  cloudSignedIn,
  syncthingConnected,
  conflictNotes,
  onSyncCloud,
  onSyncSyncthing,
  onOpenNote,
}: {
  open: boolean;
  onClose: () => void;
  cloudState: SyncTargetState;
  syncthingState: SyncTargetState;
  cloudSignedIn: boolean;
  syncthingConnected: boolean;
  conflictNotes: NoteRecord[];
  onSyncCloud: () => void;
  onSyncSyncthing: () => void;
  onOpenNote: (syncId: string) => void;
}) {
  if (!open) return null;

  const renderCard = (
    title: string,
    icon: React.ReactNode,
    state: SyncTargetState,
    connected: boolean,
    onSync: () => void,
    hint: string
  ) => (
    <div className="rounded-xl border border-paper-outline-soft bg-paper-surface-low p-4">
      <div className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          {icon}
          <div>
            <div className="text-sm font-semibold text-ink-text">{title}</div>
            <div className="text-xs text-ink-subtle">
              {connected
                ? state.statusText ||
                  (state.lastSummary ? formatSyncSummary(state.lastSummary) : 'Ready to sync')
                : hint}
            </div>
          </div>
        </div>
        <button
          type="button"
          disabled={!connected || state.phase === 'syncing'}
          onClick={onSync}
          className="inline-flex items-center gap-1.5 rounded-lg bg-ink-primary px-3 py-1.5 text-xs font-semibold text-ink-on-primary transition hover:opacity-90 disabled:opacity-40"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${state.phase === 'syncing' ? 'animate-spin' : ''}`} />
          Sync
        </button>
      </div>
    </div>
  );

  return (
    <div className="fixed inset-0 z-50 flex justify-end bg-black/35 backdrop-blur-[1px]" onClick={onClose}>
      <div
        className="flex h-full w-full max-w-sm flex-col border-l border-paper-outline-soft bg-paper-surface p-5 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between border-b border-paper-outline-soft pb-3">
          <h2 className="font-display text-xl font-semibold text-ink-text">Quick Sync</h2>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-ink-subtle hover:bg-paper-surface-mid"
            aria-label="Close sync panel"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="mt-4 space-y-3">
          {renderCard(
            'Cloud Backup',
            <Cloud className="h-5 w-5 text-ink-primary" />,
            cloudState,
            cloudSignedIn,
            onSyncCloud,
            'Sign in under Settings'
          )}
          {renderCard(
            'Syncthing Folder',
            <FolderSync className="h-5 w-5 text-ink-secondary" />,
            syncthingState,
            syncthingConnected,
            onSyncSyncthing,
            'Link folder under Settings'
          )}
        </div>

        {conflictNotes.length > 0 && (
          <div className="mt-6">
            <div className="mb-2 flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wider text-ink-accent">
              <AlertTriangle className="h-3.5 w-3.5" />
              Conflict Copies ({conflictNotes.length})
            </div>
            <div className="space-y-1.5">
              {conflictNotes.map((n) => (
                <button
                  key={n.syncId}
                  type="button"
                  onClick={() => {
                    onOpenNote(n.syncId);
                    onClose();
                  }}
                  className="w-full rounded-lg border border-ink-accent/30 bg-ink-accent-soft/40 px-3 py-2 text-left text-xs font-medium text-ink-text hover:bg-ink-accent-soft/70"
                >
                  {n.title}
                </button>
              ))}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}

export function TemplateModal({
  open,
  template,
  onClose,
  onSave,
}: {
  open: boolean;
  template: TemplateRecord | null;
  onClose: () => void;
  onSave: (data: {
    name: string;
    description: string;
    defaultTitle: string;
    collection: string;
    content: string;
  }) => void;
}) {
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [defaultTitle, setDefaultTitle] = useState('');
  const [collection, setCollection] = useState('Inbox');
  const [content, setContent] = useState('');

  useEffect(() => {
    if (open) {
      setName(template?.name ?? '');
      setDescription(template?.description ?? '');
      setDefaultTitle(template?.defaultTitle ?? '');
      setCollection(template?.collection ?? 'Inbox');
      setContent(template?.content ?? '## {{title}}\n\n- [ ] \n');
    }
  }, [open, template]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4" onClick={onClose}>
      <div
        className="w-full max-w-lg rounded-2xl border border-paper-outline-soft bg-paper-surface p-6 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="mb-4 flex items-center justify-between">
          <h2 className="font-display text-2xl font-semibold text-ink-text">
            {template ? 'Edit Template' : 'New Template'}
          </h2>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-ink-subtle hover:bg-paper-surface-mid"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <div className="space-y-3">
          <input
            value={name}
            onChange={(e) => setName(e.target.value)}
            placeholder="Template name"
            className="w-full rounded-xl border border-paper-outline-soft bg-paper-surface-low px-3.5 py-2 text-sm outline-none focus:border-ink-primary"
          />
          <input
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            placeholder="Short description"
            className="w-full rounded-xl border border-paper-outline-soft bg-paper-surface-low px-3.5 py-2 text-sm outline-none focus:border-ink-primary"
          />
          <div className="grid grid-cols-2 gap-3">
            <input
              value={defaultTitle}
              onChange={(e) => setDefaultTitle(e.target.value)}
              placeholder="Default note title"
              className="rounded-xl border border-paper-outline-soft bg-paper-surface-low px-3.5 py-2 text-sm outline-none focus:border-ink-primary"
            />
            <input
              value={collection}
              onChange={(e) => setCollection(e.target.value)}
              placeholder="Collection"
              className="rounded-xl border border-paper-outline-soft bg-paper-surface-low px-3.5 py-2 text-sm outline-none focus:border-ink-primary"
            />
          </div>
          <textarea
            value={content}
            onChange={(e) => setContent(e.target.value)}
            rows={7}
            placeholder="Use {{title}}, {{date}}, and {{time}} placeholders…"
            className="w-full rounded-xl border border-paper-outline-soft bg-paper-surface-low px-3.5 py-2.5 font-mono text-xs outline-none focus:border-ink-primary"
          />
        </div>

        <div className="mt-5 flex justify-end gap-2">
          <button
            type="button"
            onClick={onClose}
            className="rounded-xl border border-paper-outline-soft px-4 py-2 text-sm font-medium text-ink-text hover:bg-paper-surface-mid"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={() => {
              if (!name.trim()) return;
              onSave({
                name: name.trim(),
                description: description.trim(),
                defaultTitle: defaultTitle.trim() || name.trim(),
                collection: collection.trim() || 'Inbox',
                content,
              });
              onClose();
            }}
            className="rounded-xl bg-ink-primary px-4 py-2 text-sm font-semibold text-ink-on-primary hover:opacity-90"
          >
            Save Template
          </button>
        </div>
      </div>
    </div>
  );
}

export function VaultImportModal({
  preview,
  onClose,
  onConfirm,
}: {
  preview: VaultZipPreview | null;
  onClose: () => void;
  onConfirm: (policy: ConflictPolicy) => void;
}) {
  const [policy, setPolicy] = useState<ConflictPolicy>('keep_both');
  if (!preview) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4" onClick={onClose}>
      <div
        className="w-full max-w-md rounded-2xl border border-paper-outline-soft bg-paper-surface p-6 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center gap-2.5">
          <Upload className="h-5 w-5 text-ink-primary" />
          <h2 className="font-display text-xl font-semibold text-ink-text">Restore Vault Backup</h2>
        </div>
        <p className="mt-2 text-xs text-ink-subtle">
          {preview.sourceName} (Vault v{preview.schemaVersion})
        </p>

        <div className="mt-4 grid grid-cols-3 gap-2 rounded-xl bg-paper-surface-low p-3 text-center text-xs">
          <div>
            <div className="text-lg font-semibold text-ink-text">{preview.notes.length}</div>
            <div className="text-ink-subtle">Notes</div>
          </div>
          <div>
            <div className="text-lg font-semibold text-ink-text">{preview.templates.length}</div>
            <div className="text-ink-subtle">Templates</div>
          </div>
          <div>
            <div className="text-lg font-semibold text-ink-text">{preview.attachments.length}</div>
            <div className="text-ink-subtle">Photos</div>
          </div>
        </div>

        {preview.rejectedUnsafe > 0 && (
          <p className="mt-3 rounded-lg bg-ink-accent-soft/60 px-3 py-2 text-xs text-ink-on-accent-soft">
            Blocked {preview.rejectedUnsafe} unsafe archive entries automatically.
          </p>
        )}

        <div className="mt-4 space-y-2">
          <div className="text-xs font-semibold uppercase tracking-wider text-ink-subtle">
            Duplicate Handling
          </div>
          {(
            [
              ['keep_both', 'Keep both', 'Import duplicates as new copies'],
              ['skip', 'Skip duplicates', 'Keep existing notes untouched'],
              ['replace', 'Replace existing', 'Overwrite matching notes'],
            ] as const
          ).map(([id, label, desc]) => (
            <label
              key={id}
              className="flex cursor-pointer items-center gap-3 rounded-xl border border-paper-outline-soft px-3 py-2.5 text-sm hover:bg-paper-surface-low"
            >
              <input
                type="radio"
                name="policy"
                checked={policy === id}
                onChange={() => setPolicy(id)}
              />
              <div>
                <div className="font-medium text-ink-text">{label}</div>
                <div className="text-xs text-ink-subtle">{desc}</div>
              </div>
            </label>
          ))}
        </div>

        <div className="mt-5 flex justify-end gap-2">
          <button
            type="button"
            onClick={onClose}
            className="rounded-xl border border-paper-outline-soft px-4 py-2 text-sm text-ink-text"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={() => onConfirm(policy)}
            className="rounded-xl bg-ink-primary px-4 py-2 text-sm font-semibold text-ink-on-primary hover:opacity-90"
          >
            Import Backup
          </button>
        </div>
      </div>
    </div>
  );
}
