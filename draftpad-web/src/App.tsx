import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  BookOpen,
  CheckSquare,
  Cloud,
  Columns2,
  Download,
  Eye,
  FilePlus2,
  FileText,
  FolderOpen,
  ImagePlus,
  LayoutTemplate,
  Network,
  Pencil,
  Pin,
  Plus,
  RefreshCw,
  Search,
  Settings,
  Trash2,
} from 'lucide-react';
import type { User } from 'firebase/auth';
import {
  createNote,
  deleteNoteWithTombstone,
  deleteTemplateWithTombstone,
  ensureStarterContent,
  getAllNotes,
  getAllTemplates,
  getPreferences,
  saveAttachment,
  savePreferences,
  upsertNote,
  upsertTemplate,
} from './lib/db';
import {
  applyTemplateVariables,
  buildBacklinks,
  computeTaskSummary,
  exportNoteToSafeHtml,
  extractExcerpt,
  extractTags,
  extractTasksFromNote,
  toggleChecklistLine,
} from './lib/markdown';
import { compressImageFile } from './lib/images';
import {
  isFirebaseConfigured,
  signInWithGoogle,
  signOutGoogle,
  subscribeToAuth,
} from './lib/firebase';
import { OFFLINE_MARKER, runCloudBackupSync } from './lib/cloudSync';
import {
  disconnectSyncthingFolder,
  isFileSystemAccessSupported,
  pickSyncthingFolder,
  runSyncthingFolderSync,
} from './lib/syncthingSync';
import {
  exportVaultZip,
  readVaultZipFile,
  restoreVaultZip,
  type VaultZipPreview,
} from './lib/vaultZip';
import { generateSyncId } from './lib/syncCodec';
import type {
  AppPreferences,
  ConflictPolicy,
  EditorMode,
  NoteRecord,
  SyncTargetState,
  TemplateRecord,
  ViewId,
} from './lib/types';
import { formatSyncSummary } from './lib/types';
import { MarkdownView } from './components/MarkdownView';
import { GraphView } from './components/GraphView';
import {
  QuickSwitcherModal,
  QuickSyncDrawer,
  TemplateModal,
  VaultImportModal,
} from './components/Modals';
import { SettingsView } from './components/SettingsView';

interface BeforeInstallPromptEvent extends Event {
  prompt(): Promise<void>;
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>;
}

const DEFAULT_PREFS: AppPreferences = {
  themeMode: 'system',
  deviceId: 'web_init',
  includePhotosCloud: true,
  includeAttachmentsSyncthing: true,
  syncthingFolderName: '',
  autoSyncOnOpenAndSave: true,
  lastCloudSyncAt: 0,
  lastSyncthingSyncAt: 0,
};

const IDLE_SYNC: SyncTargetState = {
  phase: 'idle',
  statusText: '',
  lastSummary: null,
  pendingConflicts: 0,
};

export function App() {
  const [ready, setReady] = useState(false);
  const [notes, setNotes] = useState<NoteRecord[]>([]);
  const [templates, setTemplates] = useState<TemplateRecord[]>([]);
  const [prefs, setPrefs] = useState<AppPreferences>(DEFAULT_PREFS);
  const [view, setView] = useState<ViewId>('library');
  const [activeNoteId, setActiveNoteId] = useState<string | null>(null);
  const [editorMode, setEditorMode] = useState<EditorMode>('split');
  const [activeCollection, setActiveCollection] = useState<string>('All');
  const [searchQuery, setSearchQuery] = useState('');
  const [user, setUser] = useState<User | null>(null);
  const [cloudState, setCloudState] = useState<SyncTargetState>(IDLE_SYNC);
  const [syncthingState, setSyncthingState] = useState<SyncTargetState>(IDLE_SYNC);
  const [toast, setToast] = useState<string | null>(null);
  const [quickOpen, setQuickOpen] = useState(false);
  const [syncDrawerOpen, setSyncDrawerOpen] = useState(false);
  const [templateModal, setTemplateModal] = useState<{ open: boolean; item: TemplateRecord | null }>({
    open: false,
    item: null,
  });
  const [importPreview, setImportPreview] = useState<VaultZipPreview | null>(null);
  const [persistedStorage, setPersistedStorage] = useState<boolean | null>(null);
  const [installPrompt, setInstallPrompt] = useState<BeforeInstallPromptEvent | null>(null);
  const [isDragging, setIsDragging] = useState(false);
  const [saveLabel, setSaveLabel] = useState<'saved' | 'saving'>('saved');

  const autoSyncTimer = useRef<number | null>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const editorPaneRef = useRef<HTMLTextAreaElement>(null);
  const previewPaneRef = useRef<HTMLDivElement>(null);
  const scrollFractionRef = useRef(0);
  const syncLockRef = useRef<'editor' | 'preview' | null>(null);
  const syncUnlockTimerRef = useRef<number | null>(null);

  const showToast = useCallback((msg: string) => {
    setToast(msg);
    window.setTimeout(() => setToast((prev) => (prev === msg ? null : prev)), 3200);
  }, []);

  const refreshData = useCallback(async () => {
    const [n, t, p] = await Promise.all([getAllNotes(), getAllTemplates(), getPreferences()]);
    setNotes(n);
    setTemplates(t);
    setPrefs(p);
    setActiveNoteId((cur) => (cur && n.some((item) => item.syncId === cur) ? cur : n[0]?.syncId ?? null));
  }, []);

  // Theme application
  useEffect(() => {
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    const apply = () => {
      const dark =
        prefs.themeMode === 'dark' || (prefs.themeMode === 'system' && mq.matches);
      document.documentElement.classList.toggle('dark', dark);
    };
    apply();
    mq.addEventListener('change', apply);
    return () => mq.removeEventListener('change', apply);
  }, [prefs.themeMode]);

  // Initial load + PWA install prompt + persistent storage
  useEffect(() => {
    (async () => {
      await ensureStarterContent();
      await refreshData();
      setReady(true);
      if (navigator.storage?.persist) {
        const granted = await navigator.storage.persist().catch(() => false);
        setPersistedStorage(granted);
      }
    })();

    const unsub = subscribeToAuth(setUser);
    const onBeforeInstall = (e: Event) => {
      e.preventDefault();
      setInstallPrompt(e as BeforeInstallPromptEvent);
    };
    window.addEventListener('beforeinstallprompt', onBeforeInstall);
    return () => {
      unsub();
      window.removeEventListener('beforeinstallprompt', onBeforeInstall);
    };
  }, [refreshData]);

  const conflictNotes = useMemo(() => notes.filter((n) => n.isConflictCopy), [notes]);
  const existingTitles = useMemo(
    () => new Set(notes.map((n) => n.title.trim().toLowerCase())),
    [notes]
  );
  const collections = useMemo(() => {
    const set = new Set<string>();
    notes.forEach((n) => set.add(n.collection || 'Inbox'));
    return ['All', ...Array.from(set).sort()];
  }, [notes]);

  const activeNote = useMemo(
    () => notes.find((n) => n.syncId === activeNoteId) ?? null,
    [notes, activeNoteId]
  );

  const activeBacklinks = useMemo(
    () => (activeNote ? buildBacklinks(activeNote.title, notes, activeNote.syncId) : []),
    [activeNote, notes]
  );

  const totalEditorLines = useMemo(() => {
    if (!activeNote?.content) return 1;
    let count = 1;
    for (let i = 0; i < activeNote.content.length; i++) {
      if (activeNote.content.charCodeAt(i) === 10) count++;
    }
    return count;
  }, [activeNote?.content]);

  const lockScrollSource = useCallback((source: 'editor' | 'preview') => {
    syncLockRef.current = source;
    if (syncUnlockTimerRef.current !== null) {
      window.clearTimeout(syncUnlockTimerRef.current);
    }
    syncUnlockTimerRef.current = window.setTimeout(() => {
      syncLockRef.current = null;
      syncUnlockTimerRef.current = null;
    }, 60);
  }, []);

  const getPreviewAnchors = useCallback((previewEl: HTMLDivElement) => {
    const containerTop = previewEl.getBoundingClientRect().top;
    const nodes = previewEl.querySelectorAll<HTMLElement>('[data-source-line]');
    const anchors: Array<{ top: number; startLine: number; endLine: number }> = [];
    nodes.forEach((node) => {
      const startLine = Number(node.dataset.sourceLine);
      if (Number.isNaN(startLine)) return;
      const endLine = Number(node.dataset.sourceEndLine ?? startLine);
      const top = node.getBoundingClientRect().top - containerTop + previewEl.scrollTop;
      anchors.push({ top, startLine, endLine: Number.isNaN(endLine) ? startLine : endLine });
    });
    return anchors;
  }, []);

  const scrollPreviewToFraction = useCallback(
    (fraction: number) => {
      const previewEl = previewPaneRef.current;
      if (!previewEl) return;
      const maxScroll = Math.max(0, previewEl.scrollHeight - previewEl.clientHeight);
      if (maxScroll <= 0) {
        previewEl.scrollTop = 0;
        return;
      }
      const clamped = Math.min(1, Math.max(0, fraction));
      if (clamped <= 0.001) {
        previewEl.scrollTop = 0;
        return;
      }
      if (clamped >= 0.995) {
        previewEl.scrollTop = maxScroll;
        return;
      }
      const anchors = getPreviewAnchors(previewEl);
      if (anchors.length === 0) {
        previewEl.scrollTop = clamped * maxScroll;
        return;
      }
      const maxLine = Math.max(1, totalEditorLines - 1);
      const targetLine = clamped * maxLine;
      let idx = 0;
      for (let i = 0; i < anchors.length; i++) {
        if (anchors[i].startLine <= targetLine) idx = i;
        else break;
      }
      const current = anchors[idx];
      const next = anchors[idx + 1];
      const nextStartLine = next ? next.startLine : Math.max(current.startLine + 1, totalEditorLines);
      const nextTop = next ? next.top : previewEl.scrollHeight;
      const lineSpan = Math.max(1, nextStartLine - current.startLine);
      const within = Math.min(1, Math.max(0, (targetLine - current.startLine) / lineSpan));
      const targetTop = current.top + within * Math.max(0, nextTop - current.top);
      previewEl.scrollTop = Math.min(maxScroll, Math.max(0, targetTop));
    },
    [getPreviewAnchors, totalEditorLines]
  );

  const computePreviewFraction = useCallback((): number => {
    const previewEl = previewPaneRef.current;
    if (!previewEl) return 0;
    const maxScroll = Math.max(0, previewEl.scrollHeight - previewEl.clientHeight);
    if (maxScroll <= 0 || previewEl.scrollTop <= 1) return 0;
    if (previewEl.scrollTop >= maxScroll - 2) return 1;
    const anchors = getPreviewAnchors(previewEl);
    if (anchors.length === 0) return previewEl.scrollTop / maxScroll;
    const scrollTop = previewEl.scrollTop;
    let idx = 0;
    for (let i = 0; i < anchors.length; i++) {
      if (anchors[i].top <= scrollTop + 2) idx = i;
      else break;
    }
    const current = anchors[idx];
    const next = anchors[idx + 1];
    const nextStartLine = next ? next.startLine : Math.max(current.startLine + 1, totalEditorLines);
    const nextTop = next ? next.top : previewEl.scrollHeight;
    const pxSpan = Math.max(1, nextTop - current.top);
    const ratio = Math.min(1, Math.max(0, (scrollTop - current.top) / pxSpan));
    const linePos = current.startLine + ratio * (nextStartLine - current.startLine);
    return Math.min(1, Math.max(0, linePos / Math.max(1, totalEditorLines - 1)));
  }, [getPreviewAnchors, totalEditorLines]);

  const handleEditorScroll = useCallback(() => {
    if (syncLockRef.current === 'preview') return;
    const editorEl = editorPaneRef.current;
    if (!editorEl) return;
    const maxScroll = Math.max(0, editorEl.scrollHeight - editorEl.clientHeight);
    const fraction = maxScroll > 0 ? Math.min(1, Math.max(0, editorEl.scrollTop / maxScroll)) : 0;
    scrollFractionRef.current = fraction;
    if (editorMode === 'split' && previewPaneRef.current) {
      lockScrollSource('editor');
      scrollPreviewToFraction(fraction);
    }
  }, [editorMode, lockScrollSource, scrollPreviewToFraction]);

  const handlePreviewScroll = useCallback(() => {
    if (syncLockRef.current === 'editor') return;
    const previewEl = previewPaneRef.current;
    if (!previewEl) return;
    const fraction = computePreviewFraction();
    scrollFractionRef.current = fraction;
    if (editorMode === 'split' && editorPaneRef.current) {
      const editorEl = editorPaneRef.current;
      const maxScroll = Math.max(0, editorEl.scrollHeight - editorEl.clientHeight);
      lockScrollSource('preview');
      editorEl.scrollTop = fraction * maxScroll;
    }
  }, [editorMode, computePreviewFraction, lockScrollSource]);

  // Reset scroll position when switching notes
  useEffect(() => {
    scrollFractionRef.current = 0;
    if (editorPaneRef.current) editorPaneRef.current.scrollTop = 0;
    if (previewPaneRef.current) previewPaneRef.current.scrollTop = 0;
  }, [activeNoteId]);

  // Restore saved scroll position when switching between Edit / Split / Preview
  useEffect(() => {
    if (view !== 'library') return;
    const frame = window.requestAnimationFrame(() => {
      const fraction = scrollFractionRef.current;
      const editorEl = editorPaneRef.current;
      const previewEl = previewPaneRef.current;
      if (editorEl) {
        const maxScroll = Math.max(0, editorEl.scrollHeight - editorEl.clientHeight);
        lockScrollSource('editor');
        editorEl.scrollTop = fraction * maxScroll;
      }
      if (previewEl) {
        if (!editorEl) lockScrollSource('preview');
        scrollPreviewToFraction(fraction);
      }
    });
    return () => window.cancelAnimationFrame(frame);
  }, [editorMode, view, lockScrollSource, scrollPreviewToFraction]);

  useEffect(() => {
    return () => {
      if (syncUnlockTimerRef.current !== null) {
        window.clearTimeout(syncUnlockTimerRef.current);
      }
    };
  }, []);

  const handleUpdatePrefs = useCallback(
    async (patch: Partial<AppPreferences>) => {
      const next = { ...prefs, ...patch };
      setPrefs(next);
      await savePreferences(next);
    },
    [prefs]
  );

  const handleSyncCloud = useCallback(async () => {
    if (!user) return;
    setCloudState((s) => ({ ...s, phase: 'syncing', statusText: 'Syncing with cloud…' }));
    const summary = await runCloudBackupSync(prefs.includePhotosCloud, (text) =>
      setCloudState((s) => ({ ...s, statusText: text }))
    );
    await refreshData();
    if (summary.errorMessage === OFFLINE_MARKER) {
      setCloudState({
        phase: 'waiting_offline',
        statusText: 'Waiting for network',
        lastSummary: summary,
        pendingConflicts: conflictNotes.length,
      });
      return;
    }
    if (!summary.errorMessage) {
      const updated = { ...(await getPreferences()), lastCloudSyncAt: summary.timestampMs };
      setPrefs(updated);
      await savePreferences(updated);
    }
    setCloudState({
      phase: summary.errorMessage
        ? 'error'
        : summary.conflictsCreated > 0
          ? 'conflict'
          : 'up_to_date',
      statusText: formatSyncSummary(summary),
      lastSummary: summary,
      pendingConflicts: summary.conflictsCreated,
    });
    showToast(`Cloud: ${formatSyncSummary(summary)}`);
  }, [user, prefs.includePhotosCloud, refreshData, conflictNotes.length, showToast]);

  const handleSyncSyncthing = useCallback(
    async (interactive = true) => {
      setSyncthingState((s) => ({ ...s, phase: 'syncing', statusText: 'Scanning folder…' }));
      const summary = await runSyncthingFolderSync(
        prefs.includeAttachmentsSyncthing,
        interactive,
        (text) => setSyncthingState((s) => ({ ...s, statusText: text }))
      );
      await refreshData();
      if (!summary.errorMessage) {
        const updated = { ...(await getPreferences()), lastSyncthingSyncAt: summary.timestampMs };
        setPrefs(updated);
        await savePreferences(updated);
      }
      setSyncthingState({
        phase: summary.errorMessage
          ? 'error'
          : summary.conflictsCreated > 0
            ? 'conflict'
            : 'up_to_date',
        statusText: formatSyncSummary(summary),
        lastSummary: summary,
        pendingConflicts: summary.conflictsCreated,
      });
      showToast(`Syncthing: ${formatSyncSummary(summary)}`);
    },
    [prefs.includeAttachmentsSyncthing, refreshData, showToast]
  );

  const scheduleAutoSync = useCallback(() => {
    if (!prefs.autoSyncOnOpenAndSave) return;
    if (autoSyncTimer.current) window.clearTimeout(autoSyncTimer.current);
    autoSyncTimer.current = window.setTimeout(() => {
      if (user && navigator.onLine) void handleSyncCloud();
      if (prefs.syncthingFolderName && isFileSystemAccessSupported()) {
        void handleSyncSyncthing(false);
      }
    }, 2500);
  }, [prefs.autoSyncOnOpenAndSave, prefs.syncthingFolderName, user, handleSyncCloud, handleSyncSyncthing]);

  const handleEditNote = useCallback(
    async (patch: Partial<NoteRecord>) => {
      if (!activeNote) return;
      setSaveLabel('saving');
      const updated: NoteRecord = { ...activeNote, ...patch, updatedAt: Date.now() };
      setNotes((prev) => prev.map((n) => (n.syncId === updated.syncId ? updated : n)));
      await upsertNote(updated);
      setSaveLabel('saved');
      scheduleAutoSync();
    },
    [activeNote, scheduleAutoSync]
  );

  const handleCreateNote = useCallback(
    async (title = 'Untitled Note', collection = activeCollection === 'All' ? 'Inbox' : activeCollection, content = '') => {
      const created = await createNote(title, collection, content);
      await refreshData();
      setActiveNoteId(created.syncId);
      setView('library');
      scheduleAutoSync();
    },
    [activeCollection, refreshData, scheduleAutoSync]
  );

  const handleDeleteNote = useCallback(
    async (syncId: string) => {
      await deleteNoteWithTombstone(syncId);
      await refreshData();
      showToast('Note deleted');
      scheduleAutoSync();
    },
    [refreshData, showToast, scheduleAutoSync]
  );

  const handleWikiLinkClick = useCallback(
    async (targetTitle: string) => {
      const match = notes.find((n) => n.title.toLowerCase() === targetTitle.toLowerCase());
      if (match) {
        setActiveNoteId(match.syncId);
        setView('library');
      } else {
        await handleCreateNote(targetTitle, 'Inbox', `# ${targetTitle}\n\n`);
      }
    },
    [notes, handleCreateNote]
  );

  const handleAttachImages = useCallback(
    async (files: FileList | File[]) => {
      if (!activeNote) return;
      const inserted: string[] = [];
      for (const file of Array.from(files)) {
        if (file.type.startsWith('image/')) {
          const compressed = await compressImageFile(file);
          await saveAttachment({ ...compressed, updatedAt: Date.now() }, true);
          inserted.push(`![${file.name}](_attachments/${compressed.fileName})`);
        } else if (/\.(md|markdown|txt)$/i.test(file.name)) {
          const text = await file.text();
          const title = file.name.replace(/\.(md|markdown|txt)$/i, '');
          await handleCreateNote(title, 'Inbox', text);
          showToast(`Imported "${title}"`);
        }
      }
      if (inserted.length > 0) {
        const nextContent = `${activeNote.content.trimEnd()}\n\n${inserted.join('\n\n')}\n`;
        await handleEditNote({ content: nextContent });
        showToast(`Attached ${inserted.length} ${inserted.length === 1 ? 'photo' : 'photos'}`);
      }
    },
    [activeNote, handleCreateNote, handleEditNote, showToast]
  );

  const handleExportHtml = useCallback(() => {
    if (!activeNote) return;
    const html = exportNoteToSafeHtml(activeNote);
    const blob = new Blob([html], { type: 'text/html;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${activeNote.title.replace(/[^a-zA-Z0-9_-]/g, '_') || 'note'}.html`;
    a.click();
    URL.revokeObjectURL(url);
  }, [activeNote]);

  // Keyboard shortcuts
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const mod = e.metaKey || e.ctrlKey;
      if (!mod) return;
      const k = e.key.toLowerCase();
      if (k === 'k') {
        e.preventDefault();
        setQuickOpen(true);
      } else if (k === 'n') {
        e.preventDefault();
        void handleCreateNote();
      } else if (k === 'f' && e.shiftKey) {
        e.preventDefault();
        setView('search');
      } else if (k === 'p') {
        e.preventDefault();
        setEditorMode((m) => (m === 'split' ? 'preview' : m === 'preview' ? 'edit' : 'split'));
      } else if (k === 's') {
        e.preventDefault();
        if (user) void handleSyncCloud();
        if (prefs.syncthingFolderName && isFileSystemAccessSupported()) {
          void handleSyncSyncthing(false);
        }
        showToast('Saved locally');
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [handleCreateNote, handleSyncCloud, handleSyncSyncthing, prefs.syncthingFolderName, user, showToast]);

  const filteredNotes = useMemo(() => {
    return activeCollection === 'All'
      ? notes
      : notes.filter((n) => n.collection === activeCollection);
  }, [notes, activeCollection]);

  const searchResults = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    if (!q) return notes;
    return notes.filter(
      (n) =>
        n.title.toLowerCase().includes(q) ||
        n.collection.toLowerCase().includes(q) ||
        n.content.toLowerCase().includes(q)
    );
  }, [notes, searchQuery]);

  const allTasks = useMemo(() => notes.flatMap(extractTasksFromNote), [notes]);
  const completedTasksCount = allTasks.filter((t) => t.checked).length;

  const overallSyncLabel = useMemo(() => {
    if (cloudState.phase === 'syncing' || syncthingState.phase === 'syncing') return 'Syncing…';
    if (conflictNotes.length > 0) return `${conflictNotes.length} conflict${conflictNotes.length > 1 ? 's' : ''}`;
    if (!navigator.onLine) return 'Offline';
    if (cloudState.phase === 'error' || syncthingState.phase === 'error') return 'Sync issue';
    if (user || prefs.syncthingFolderName) return 'Synced';
    return 'Local only';
  }, [cloudState.phase, syncthingState.phase, conflictNotes.length, user, prefs.syncthingFolderName]);

  if (!ready) {
    return (
      <div className="flex h-full items-center justify-center bg-paper-bg text-ink-subtle">
        Loading Draftpad…
      </div>
    );
  }

  return (
    <div
      className="flex h-full overflow-hidden bg-paper-bg text-ink-text"
      onDragOver={(e) => {
        e.preventDefault();
        setIsDragging(true);
      }}
      onDragLeave={(e) => {
        if (e.currentTarget === e.target) setIsDragging(false);
      }}
      onDrop={(e) => {
        e.preventDefault();
        setIsDragging(false);
        if (e.dataTransfer.files.length > 0) void handleAttachImages(e.dataTransfer.files);
      }}
    >
      {/* Left Navigation Rail */}
      <aside className="flex w-16 shrink-0 flex-col items-center justify-between border-r border-paper-outline-soft bg-paper-surface-low py-4 md:w-20">
        <div className="flex flex-col items-center gap-2">
          <div className="mb-3 flex h-10 w-10 items-center justify-center rounded-xl bg-ink-primary font-display text-lg font-bold text-ink-on-primary shadow-sm">
            D
          </div>
          {(
            [
              ['library', 'Notes', BookOpen],
              ['index', 'Index', FolderOpen],
              ['tasks', 'Tasks', CheckSquare],
              ['templates', 'Templates', LayoutTemplate],
              ['graph', 'Graph', Network],
              ['search', 'Search', Search],
            ] as Array<[ViewId, string, typeof BookOpen]>
          ).map(([id, label, Icon]) => {
            const active = view === id;
            return (
              <button
                key={id}
                type="button"
                onClick={() => setView(id)}
                className={`flex w-14 flex-col items-center gap-1 rounded-xl py-2 text-[10px] font-medium transition ${
                  active
                    ? 'bg-ink-primary-soft text-ink-on-primary-soft'
                    : 'text-ink-subtle hover:bg-paper-surface-mid hover:text-ink-text'
                }`}
                title={label}
              >
                <Icon className="h-[18px] w-[18px]" />
                <span className="hidden md:inline">{label}</span>
              </button>
            );
          })}
        </div>

        <div className="flex flex-col items-center gap-2">
          {installPrompt && (
            <button
              type="button"
              onClick={async () => {
                await installPrompt.prompt();
                await installPrompt.userChoice;
                setInstallPrompt(null);
              }}
              className="flex w-14 flex-col items-center gap-1 rounded-xl bg-ink-accent-soft py-2 text-[10px] font-semibold text-ink-on-accent-soft"
              title="Install Draftpad app"
            >
              <Download className="h-4 w-4" />
              <span className="hidden md:inline">Install</span>
            </button>
          )}
          <button
            type="button"
            onClick={() => setSyncDrawerOpen(true)}
            className={`flex w-14 flex-col items-center gap-1 rounded-xl py-2 text-[10px] font-medium transition ${
              conflictNotes.length > 0
                ? 'bg-ink-accent-soft text-ink-on-accent-soft'
                : 'text-ink-subtle hover:bg-paper-surface-mid'
            }`}
            title={`Sync status: ${overallSyncLabel}`}
          >
            <RefreshCw
              className={`h-[18px] w-[18px] ${
                cloudState.phase === 'syncing' || syncthingState.phase === 'syncing'
                  ? 'animate-spin'
                  : ''
              }`}
            />
            <span className="hidden md:inline">Sync</span>
          </button>
          <button
            type="button"
            onClick={() => setView('settings')}
            className={`flex w-14 flex-col items-center gap-1 rounded-xl py-2 text-[10px] font-medium transition ${
              view === 'settings'
                ? 'bg-ink-primary-soft text-ink-on-primary-soft'
                : 'text-ink-subtle hover:bg-paper-surface-mid'
            }`}
            title="Settings"
          >
            <Settings className="h-[18px] w-[18px]" />
            <span className="hidden md:inline">Settings</span>
          </button>
        </div>
      </aside>

      {/* Main Content */}
      <main className="flex min-w-0 flex-1 flex-col overflow-hidden">
        {/* Compact Setup / Status Strip */}
        <header className="flex h-12 shrink-0 items-center justify-between border-b border-paper-outline-soft bg-paper-surface px-4">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setQuickOpen(true)}
              className="inline-flex items-center gap-2 rounded-lg border border-paper-outline-soft bg-paper-surface-low px-3 py-1 text-xs text-ink-subtle transition hover:bg-paper-surface-mid"
            >
              <Search className="h-3.5 w-3.5" />
              <span>Quick Switcher…</span>
              <kbd className="rounded bg-paper-surface px-1 py-0.5 font-mono text-[10px]">⌘K</kbd>
            </button>
            <span className="hidden text-xs text-ink-subtle sm:inline">
              {saveLabel === 'saving' ? 'Saving…' : 'Saved locally'}
            </span>
          </div>

          <div className="flex items-center gap-2">
            {!user && !prefs.syncthingFolderName && (
              <button
                type="button"
                onClick={() => setView('settings')}
                className="hidden items-center gap-1.5 rounded-full bg-ink-primary-soft px-3 py-1 text-xs font-medium text-ink-on-primary-soft sm:inline-flex"
              >
                <Cloud className="h-3.5 w-3.5" />
                Connect Sync
              </button>
            )}
            <button
              type="button"
              onClick={() => setSyncDrawerOpen(true)}
              className={`inline-flex items-center gap-1.5 rounded-full px-3 py-1 text-xs font-medium transition ${
                conflictNotes.length > 0
                  ? 'bg-ink-accent-soft text-ink-on-accent-soft'
                  : 'bg-paper-surface-mid text-ink-text hover:bg-paper-surface-high'
              }`}
            >
              {conflictNotes.length > 0 && <AlertTriangle className="h-3.5 w-3.5" />}
              <span>{overallSyncLabel}</span>
            </button>
          </div>
        </header>

        {/* Active View */}
        <div className="min-h-0 flex-1 overflow-hidden">
          {view === 'library' && (
            <div className="flex h-full overflow-hidden">
              {/* Note List Column */}
              <div className="flex w-64 shrink-0 flex-col border-r border-paper-outline-soft bg-paper-surface-low lg:w-72">
                <div className="flex items-center justify-between px-3.5 py-3">
                  <h2 className="font-display text-lg font-semibold text-ink-text">Notes</h2>
                  <button
                    type="button"
                    onClick={() => void handleCreateNote()}
                    className="inline-flex items-center gap-1 rounded-lg bg-ink-primary px-2.5 py-1.5 text-xs font-semibold text-ink-on-primary hover:opacity-90"
                    title="New note (Ctrl/Cmd + N)"
                  >
                    <Plus className="h-3.5 w-3.5" />
                    New
                  </button>
                </div>

                <div className="flex gap-1.5 overflow-x-auto px-3 pb-2.5">
                  {collections.map((col) => (
                    <button
                      key={col}
                      type="button"
                      onClick={() => setActiveCollection(col)}
                      className={`shrink-0 rounded-full px-2.5 py-1 text-[11px] font-medium transition ${
                        activeCollection === col
                          ? 'bg-ink-primary text-ink-on-primary'
                          : 'bg-paper-surface text-ink-subtle hover:bg-paper-surface-mid'
                      }`}
                    >
                      {col}
                    </button>
                  ))}
                </div>

                <div className="flex-1 space-y-1 overflow-y-auto px-2 pb-4">
                  {filteredNotes.map((n) => {
                    const active = n.syncId === activeNoteId;
                    const tSum = computeTaskSummary(n.content);
                    return (
                      <button
                        key={n.syncId}
                        type="button"
                        onClick={() => setActiveNoteId(n.syncId)}
                        className={`w-full rounded-xl p-3 text-left transition ${
                          active
                            ? 'bg-paper-surface shadow-sm ring-1 ring-ink-primary/25'
                            : 'hover:bg-paper-surface/70'
                        }`}
                      >
                        <div className="flex items-start justify-between gap-2">
                          <span className="truncate text-sm font-semibold text-ink-text">
                            {n.title}
                          </span>
                          {n.isPinned && <Pin className="mt-0.5 h-3.5 w-3.5 shrink-0 text-ink-primary" />}
                        </div>
                        <p className="mt-1 line-clamp-2 text-xs text-ink-subtle">
                          {extractExcerpt(n.content, 85) || 'Empty note'}
                        </p>
                        <div className="mt-2 flex flex-wrap items-center gap-1.5 text-[10px] font-medium text-ink-subtle">
                          <span className="rounded bg-paper-surface-mid px-1.5 py-0.5">
                            {n.collection}
                          </span>
                          {tSum.total > 0 && (
                            <span className="rounded bg-ink-primary-soft/60 px-1.5 py-0.5 text-ink-on-primary-soft">
                              {tSum.completed}/{tSum.total}
                            </span>
                          )}
                          {n.isConflictCopy && (
                            <span className="rounded bg-ink-accent-soft px-1.5 py-0.5 text-ink-on-accent-soft">
                              Conflict
                            </span>
                          )}
                        </div>
                      </button>
                    );
                  })}
                  {filteredNotes.length === 0 && (
                    <div className="px-3 py-8 text-center text-xs text-ink-subtle">
                      No notes in this collection yet.
                    </div>
                  )}
                </div>
              </div>

              {/* Editor + Live Preview Pane */}
              {activeNote ? (
                <div className="flex min-w-0 flex-1 flex-col overflow-hidden bg-paper-surface">
                  {/* Editor Toolbar */}
                  <div className="flex flex-wrap items-center justify-between gap-2 border-b border-paper-outline-soft px-5 py-2.5">
                    <div className="flex min-w-0 flex-1 items-center gap-2">
                      <input
                        value={activeNote.title}
                        onChange={(e) => void handleEditNote({ title: e.target.value })}
                        className="min-w-0 flex-1 bg-transparent font-display text-xl font-semibold text-ink-text outline-none"
                        placeholder="Note title"
                      />
                      <input
                        value={activeNote.collection}
                        onChange={(e) => void handleEditNote({ collection: e.target.value })}
                        className="hidden w-28 rounded-lg border border-paper-outline-soft bg-paper-surface-low px-2.5 py-1 text-xs text-ink-subtle outline-none focus:border-ink-primary sm:block"
                        placeholder="Collection"
                        title="Collection"
                      />
                    </div>

                    <div className="flex items-center gap-1">
                      <div className="mr-1 flex rounded-lg border border-paper-outline-soft bg-paper-surface-low p-0.5">
                        {(
                          [
                            ['edit', Pencil, 'Edit only'],
                            ['split', Columns2, 'Split view'],
                            ['preview', Eye, 'Preview only'],
                          ] as Array<[EditorMode, typeof Eye, string]>
                        ).map(([mode, Icon, label]) => (
                          <button
                            key={mode}
                            type="button"
                            onClick={() => setEditorMode(mode)}
                            title={label}
                            className={`rounded-md p-1.5 transition ${
                              editorMode === mode
                                ? 'bg-paper-surface text-ink-primary shadow-sm'
                                : 'text-ink-subtle hover:text-ink-text'
                            }`}
                          >
                            <Icon className="h-3.5 w-3.5" />
                          </button>
                        ))}
                      </div>

                      <button
                        type="button"
                        onClick={() => fileInputRef.current?.click()}
                        title="Attach photo"
                        className="rounded-lg p-1.5 text-ink-subtle hover:bg-paper-surface-mid hover:text-ink-text"
                      >
                        <ImagePlus className="h-4 w-4" />
                      </button>
                      <input
                        ref={fileInputRef}
                        type="file"
                        accept="image/*,.md,.markdown,.txt"
                        multiple
                        className="hidden"
                        onChange={(e) => {
                          if (e.target.files) void handleAttachImages(e.target.files);
                          e.target.value = '';
                        }}
                      />

                      <button
                        type="button"
                        onClick={() => void handleEditNote({ isPinned: !activeNote.isPinned })}
                        title={activeNote.isPinned ? 'Unpin note' : 'Pin note'}
                        className={`rounded-lg p-1.5 transition ${
                          activeNote.isPinned
                            ? 'bg-ink-primary-soft text-ink-primary'
                            : 'text-ink-subtle hover:bg-paper-surface-mid'
                        }`}
                      >
                        <Pin className="h-4 w-4" />
                      </button>
                      <button
                        type="button"
                        onClick={handleExportHtml}
                        title="Export safe HTML"
                        className="rounded-lg p-1.5 text-ink-subtle hover:bg-paper-surface-mid hover:text-ink-text"
                      >
                        <Download className="h-4 w-4" />
                      </button>
                      <button
                        type="button"
                        onClick={() => void handleDeleteNote(activeNote.syncId)}
                        title="Delete note"
                        className="rounded-lg p-1.5 text-ink-subtle hover:bg-ink-error-soft hover:text-ink-error"
                      >
                        <Trash2 className="h-4 w-4" />
                      </button>
                    </div>
                  </div>

                  {/* Panes */}
                  <div className="flex min-h-0 flex-1 overflow-hidden">
                    {editorMode !== 'preview' && (
                      <textarea
                        ref={editorPaneRef}
                        onScroll={handleEditorScroll}
                        value={activeNote.content}
                        onChange={(e) => void handleEditNote({ content: e.target.value })}
                        placeholder="Write Markdown, [[WikiLinks]], #tags, checklists (- [ ] ), or drag photos here…"
                        className={`h-full resize-none bg-paper-bg/45 p-6 font-mono text-[13.5px] leading-relaxed text-ink-text outline-none ${
                          editorMode === 'split' ? 'w-1/2 border-r border-paper-outline-soft' : 'w-full'
                        }`}
                      />
                    )}
                    {editorMode !== 'edit' && (
                      <div
                        ref={previewPaneRef}
                        onScroll={handlePreviewScroll}
                        className={`h-full overflow-y-auto p-6 lg:px-10 ${
                          editorMode === 'split' ? 'w-1/2' : 'w-full max-w-4xl mx-auto'
                        }`}
                      >
                        <MarkdownView
                          markdown={activeNote.content}
                          existingTitles={existingTitles}
                          onWikiLinkClick={(target) => void handleWikiLinkClick(target)}
                          onTagClick={(tag) => {
                            setSearchQuery(`#${tag}`);
                            setView('search');
                          }}
                          onToggleTask={(idx) =>
                            void handleEditNote({
                              content: toggleChecklistLine(activeNote.content, idx),
                            })
                          }
                        />

                        {activeBacklinks.length > 0 && (
                          <div className="mt-8 border-t border-paper-outline-soft pt-4">
                            <div className="mb-2 text-xs font-semibold uppercase tracking-wider text-ink-subtle">
                              Backlinks ({activeBacklinks.length})
                            </div>
                            <div className="flex flex-wrap gap-2">
                              {activeBacklinks.map((bl) => (
                                <button
                                  key={bl.syncId}
                                  type="button"
                                  onClick={() => setActiveNoteId(bl.syncId)}
                                  className="inline-flex items-center gap-1.5 rounded-lg border border-paper-outline-soft bg-paper-surface-low px-2.5 py-1 text-xs font-medium text-ink-text hover:bg-paper-surface-mid"
                                >
                                  <FileText className="h-3.5 w-3.5 text-ink-primary" />
                                  {bl.title}
                                </button>
                              ))}
                            </div>
                          </div>
                        )}
                      </div>
                    )}
                  </div>
                </div>
              ) : (
                <div className="flex flex-1 flex-col items-center justify-center gap-3 text-ink-subtle">
                  <FilePlus2 className="h-8 w-8 opacity-60" />
                  <p className="text-sm">Select a note or create a new one.</p>
                  <button
                    type="button"
                    onClick={() => void handleCreateNote()}
                    className="rounded-xl bg-ink-primary px-4 py-2 text-xs font-semibold text-ink-on-primary"
                  >
                    Create Note
                  </button>
                </div>
              )}
            </div>
          )}

          {view === 'index' && (
            <div className="h-full overflow-y-auto p-6">
              <div className="mx-auto max-w-4xl">
                <h1 className="font-display text-3xl font-semibold text-ink-text">Index</h1>
                <p className="mt-1 text-sm text-ink-subtle">
                  {notes.length} notes across {collections.length - 1} collections.
                </p>
                <div className="mt-6 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
                  {collections
                    .filter((c) => c !== 'All')
                    .map((col) => {
                      const items = notes.filter((n) => n.collection === col);
                      const tags = Array.from(
                        new Set(items.flatMap((n) => extractTags(n.content)))
                      ).slice(0, 4);
                      return (
                        <button
                          key={col}
                          type="button"
                          onClick={() => {
                            setActiveCollection(col);
                            setView('library');
                          }}
                          className="rounded-2xl border border-paper-outline-soft bg-paper-surface p-5 text-left shadow-sm transition hover:border-ink-primary/50"
                        >
                          <div className="font-display text-xl font-semibold text-ink-text">{col}</div>
                          <div className="mt-1 text-xs text-ink-subtle">
                            {items.length} {items.length === 1 ? 'note' : 'notes'}
                          </div>
                          {tags.length > 0 && (
                            <div className="mt-3 flex flex-wrap gap-1">
                              {tags.map((t) => (
                                <span
                                  key={t}
                                  className="rounded-full bg-paper-surface-mid px-2 py-0.5 text-[10px] text-ink-secondary"
                                >
                                  #{t}
                                </span>
                              ))}
                            </div>
                          )}
                        </button>
                      );
                    })}
                </div>
              </div>
            </div>
          )}

          {view === 'tasks' && (
            <div className="h-full overflow-y-auto p-6">
              <div className="mx-auto max-w-3xl">
                <h1 className="font-display text-3xl font-semibold text-ink-text">Tasks</h1>
                <p className="mt-1 text-sm text-ink-subtle">
                  {completedTasksCount} of {allTasks.length} checklist items complete.
                </p>
                {allTasks.length > 0 && (
                  <div className="mt-4 h-2 overflow-hidden rounded-full bg-paper-surface-mid">
                    <div
                      className="h-full rounded-full bg-ink-primary transition-all"
                      style={{
                        width: `${Math.round((completedTasksCount / allTasks.length) * 100)}%`,
                      }}
                    />
                  </div>
                )}

                <div className="mt-6 space-y-2">
                  {allTasks.map((task, idx) => (
                    <div
                      key={`${task.noteSyncId}-${task.lineIndex}-${idx}`}
                      className="flex items-center justify-between gap-3 rounded-xl border border-paper-outline-soft bg-paper-surface px-4 py-3"
                    >
                      <label className="flex cursor-pointer items-center gap-3 text-sm">
                        <input
                          type="checkbox"
                          checked={task.checked}
                          onChange={async () => {
                            const note = notes.find((n) => n.syncId === task.noteSyncId);
                            if (!note) return;
                            const updated: NoteRecord = {
                              ...note,
                              content: toggleChecklistLine(note.content, task.lineIndex),
                              updatedAt: Date.now(),
                            };
                            await upsertNote(updated);
                            await refreshData();
                            scheduleAutoSync();
                          }}
                          className="h-4 w-4 accent-[#1E5255]"
                        />
                        <span className={task.checked ? 'text-ink-subtle line-through' : ''}>
                          {task.text}
                        </span>
                      </label>
                      <button
                        type="button"
                        onClick={() => {
                          setActiveNoteId(task.noteSyncId);
                          setView('library');
                        }}
                        className="shrink-0 rounded-lg bg-paper-surface-mid px-2 py-1 text-[11px] font-medium text-ink-subtle hover:text-ink-text"
                      >
                        {task.noteTitle}
                      </button>
                    </div>
                  ))}
                  {allTasks.length === 0 && (
                    <p className="py-12 text-center text-sm text-ink-subtle">
                      Add <code className="font-mono">- [ ] Task</code> inside any note to track it here.
                    </p>
                  )}
                </div>
              </div>
            </div>
          )}

          {view === 'templates' && (
            <div className="h-full overflow-y-auto p-6">
              <div className="mx-auto max-w-4xl">
                <div className="flex items-center justify-between">
                  <div>
                    <h1 className="font-display text-3xl font-semibold text-ink-text">Templates</h1>
                    <p className="mt-1 text-sm text-ink-subtle">
                      Reusable Markdown blueprints synced with Cloud Backup and Vault `.zip`.
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => setTemplateModal({ open: true, item: null })}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-ink-primary px-4 py-2 text-xs font-semibold text-ink-on-primary hover:opacity-90"
                  >
                    <Plus className="h-4 w-4" />
                    New Template
                  </button>
                </div>

                <div className="mt-6 grid gap-4 sm:grid-cols-2">
                  {templates.map((tpl) => (
                    <div
                      key={tpl.syncId}
                      className="flex flex-col justify-between rounded-2xl border border-paper-outline-soft bg-paper-surface p-5 shadow-sm"
                    >
                      <div>
                        <div className="flex items-start justify-between gap-2">
                          <h3 className="font-display text-xl font-semibold text-ink-text">
                            {tpl.name}
                          </h3>
                          <span className="rounded-full bg-paper-surface-mid px-2 py-0.5 text-[10px] text-ink-subtle">
                            {tpl.collection}
                          </span>
                        </div>
                        {tpl.description && (
                          <p className="mt-1 text-xs text-ink-subtle">{tpl.description}</p>
                        )}
                      </div>
                      <div className="mt-4 flex items-center gap-2">
                        <button
                          type="button"
                          onClick={() =>
                            void handleCreateNote(
                              tpl.defaultTitle,
                              tpl.collection,
                              applyTemplateVariables(tpl.content, tpl.defaultTitle)
                            )
                          }
                          className="rounded-xl bg-ink-primary px-3 py-1.5 text-xs font-semibold text-ink-on-primary hover:opacity-90"
                        >
                          Use Template
                        </button>
                        <button
                          type="button"
                          onClick={() => setTemplateModal({ open: true, item: tpl })}
                          className="rounded-xl border border-paper-outline-soft px-3 py-1.5 text-xs font-medium text-ink-text hover:bg-paper-surface-mid"
                        >
                          Edit
                        </button>
                        <button
                          type="button"
                          onClick={async () => {
                            await deleteTemplateWithTombstone(tpl.syncId);
                            await refreshData();
                            scheduleAutoSync();
                          }}
                          className="ml-auto rounded-lg p-1.5 text-ink-subtle hover:bg-ink-error-soft hover:text-ink-error"
                          title="Delete template"
                        >
                          <Trash2 className="h-4 w-4" />
                        </button>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          )}

          {view === 'graph' && (
            <GraphView
              notes={notes}
              onOpenNote={(id) => {
                setActiveNoteId(id);
                setView('library');
              }}
            />
          )}

          {view === 'search' && (
            <div className="h-full overflow-y-auto p-6">
              <div className="mx-auto max-w-3xl">
                <h1 className="font-display text-3xl font-semibold text-ink-text">Search</h1>
                <div className="mt-4 flex items-center gap-2 rounded-2xl border border-paper-outline-soft bg-paper-surface px-4 py-3 shadow-sm">
                  <Search className="h-4 w-4 text-ink-subtle" />
                  <input
                    autoFocus
                    value={searchQuery}
                    onChange={(e) => setSearchQuery(e.target.value)}
                    placeholder="Search note titles, collections, #tags, or content…"
                    className="w-full bg-transparent text-sm text-ink-text outline-none"
                  />
                </div>
                <div className="mt-4 space-y-2">
                  {searchResults.map((n) => (
                    <button
                      key={n.syncId}
                      type="button"
                      onClick={() => {
                        setActiveNoteId(n.syncId);
                        setView('library');
                      }}
                      className="w-full rounded-xl border border-paper-outline-soft bg-paper-surface p-4 text-left transition hover:border-ink-primary/50"
                    >
                      <div className="flex items-center justify-between">
                        <span className="font-semibold text-ink-text">{n.title}</span>
                        <span className="rounded bg-paper-surface-mid px-2 py-0.5 text-[11px] text-ink-subtle">
                          {n.collection}
                        </span>
                      </div>
                      <p className="mt-1 text-xs text-ink-subtle">{extractExcerpt(n.content, 160)}</p>
                    </button>
                  ))}
                </div>
              </div>
            </div>
          )}

          {view === 'settings' && (
            <div className="h-full overflow-y-auto">
              <SettingsView
                prefs={prefs}
                user={user}
                cloudState={cloudState}
                syncthingState={syncthingState}
                persistedStorage={persistedStorage}
                onUpdatePrefs={(p) => void handleUpdatePrefs(p)}
                onSignIn={async () => {
                  try {
                    const signedIn = await signInWithGoogle();
                    setUser(signedIn);
                    showToast(`Signed in as ${signedIn.email}`);
                    void handleSyncCloud();
                  } catch (err) {
                    if (!isFirebaseConfigured) {
                      showToast('Configure .env.local with Firebase Web config first.');
                    } else {
                      showToast(err instanceof Error ? err.message : 'Sign-in cancelled.');
                    }
                  }
                }}
                onSignOut={async () => {
                  await signOutGoogle();
                  setUser(null);
                  setCloudState(IDLE_SYNC);
                  showToast('Signed out');
                }}
                onSyncCloud={() => void handleSyncCloud()}
                onLinkSyncthing={async () => {
                  try {
                    const name = await pickSyncthingFolder();
                    await handleUpdatePrefs({ syncthingFolderName: name });
                    showToast(`Linked "${name}"`);
                    void handleSyncSyncthing(true);
                  } catch (err) {
                    showToast(err instanceof Error ? err.message : 'Folder selection cancelled.');
                  }
                }}
                onUnlinkSyncthing={async () => {
                  await disconnectSyncthingFolder();
                  await handleUpdatePrefs({ syncthingFolderName: '' });
                  setSyncthingState(IDLE_SYNC);
                  showToast('Syncthing folder disconnected');
                }}
                onSyncSyncthing={() => void handleSyncSyncthing(true)}
                onExportVaultZip={async () => {
                  const { blob, fileName } = await exportVaultZip();
                  const url = URL.createObjectURL(blob);
                  const a = document.createElement('a');
                  a.href = url;
                  a.download = fileName;
                  a.click();
                  URL.revokeObjectURL(url);
                  showToast(`Exported ${fileName}`);
                }}
                onPickVaultZip={async (file) => {
                  try {
                    const preview = await readVaultZipFile(file);
                    setImportPreview(preview);
                  } catch (err) {
                    showToast(err instanceof Error ? err.message : 'Could not read .zip backup.');
                  }
                }}
              />
            </div>
          )}
        </div>
      </main>

      {/* Drag & Drop Overlay */}
      {isDragging && (
        <div className="pointer-events-none fixed inset-0 z-50 flex items-center justify-center border-4 border-dashed border-ink-primary bg-ink-primary/10 backdrop-blur-[1px]">
          <div className="rounded-2xl bg-paper-surface px-6 py-4 text-sm font-semibold text-ink-primary shadow-xl">
            Drop images to attach or Markdown files to import
          </div>
        </div>
      )}

      {/* Modals & Drawers */}
      <QuickSwitcherModal
        open={quickOpen}
        notes={notes}
        onClose={() => setQuickOpen(false)}
        onSelectNote={(id) => {
          setActiveNoteId(id);
          setView('library');
        }}
        onCreateNote={(title) => void handleCreateNote(title)}
      />

      <QuickSyncDrawer
        open={syncDrawerOpen}
        onClose={() => setSyncDrawerOpen(false)}
        cloudState={cloudState}
        syncthingState={syncthingState}
        cloudSignedIn={Boolean(user)}
        syncthingConnected={Boolean(prefs.syncthingFolderName && isFileSystemAccessSupported())}
        conflictNotes={conflictNotes}
        onSyncCloud={() => void handleSyncCloud()}
        onSyncSyncthing={() => void handleSyncSyncthing(true)}
        onOpenNote={(id) => {
          setActiveNoteId(id);
          setView('library');
        }}
      />

      <TemplateModal
        open={templateModal.open}
        template={templateModal.item}
        onClose={() => setTemplateModal({ open: false, item: null })}
        onSave={async (data) => {
          const now = Date.now();
          if (templateModal.item) {
            await upsertTemplate({ ...templateModal.item, ...data, updatedAt: now });
          } else {
            await upsertTemplate({
              syncId: generateSyncId('tpl'),
              ...data,
              isConflictCopy: false,
              createdAt: now,
              updatedAt: now,
            });
          }
          await refreshData();
          scheduleAutoSync();
        }}
      />

      <VaultImportModal
        preview={importPreview}
        onClose={() => setImportPreview(null)}
        onConfirm={async (policy: ConflictPolicy) => {
          if (!importPreview) return;
          const res = await restoreVaultZip(importPreview, policy);
          setImportPreview(null);
          await refreshData();
          showToast(
            `Restored ${res.notesAdded} new, ${res.notesReplaced} replaced, ${res.templatesAdded} templates, ${res.attachmentsAdded} photos`
          );
          scheduleAutoSync();
        }}
      />

      {/* Toast */}
      {toast && (
        <div className="fixed bottom-5 right-5 z-50 rounded-xl bg-ink-text px-4 py-2.5 text-xs font-medium text-paper-bg shadow-xl">
          {toast}
        </div>
      )}
    </div>
  );
}
