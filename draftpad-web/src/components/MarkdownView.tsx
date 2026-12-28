import { useEffect, useState, type ReactNode } from 'react';
import { Check, Copy, Info, Lightbulb, AlertTriangle, Sparkles } from 'lucide-react';
import {
  extractAttachmentFileName,
  isSafeUrl,
  parseMarkdownBlocks,
  type CalloutKind,
} from '../lib/markdown';
import { getAttachment } from '../lib/db';

interface MarkdownViewProps {
  markdown: string;
  existingTitles: Set<string>;
  onWikiLinkClick: (targetTitle: string) => void;
  onTagClick?: (tag: string) => void;
  onToggleTask?: (lineIndex: number) => void;
  attachmentVersion?: number;
}

function AttachmentImage({ fileName, alt }: { fileName: string; alt: string }) {
  const [url, setUrl] = useState<string | null>(null);
  const [missing, setMissing] = useState(false);

  useEffect(() => {
    let active = true;
    let objectUrl: string | null = null;
    getAttachment(fileName).then((rec) => {
      if (!active) return;
      if (!rec) {
        setMissing(true);
        return;
      }
      const blob = new Blob([rec.bytes], { type: rec.mimeType || 'image/jpeg' });
      objectUrl = URL.createObjectURL(blob);
      setUrl(objectUrl);
      setMissing(false);
    });
    return () => {
      active = false;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [fileName]);

  if (missing) {
    return (
      <span className="inline-flex items-center gap-1.5 rounded-lg border border-dashed border-paper-outline-soft bg-paper-surface-low px-3 py-2 text-xs text-ink-subtle">
        Missing attachment: {fileName}
      </span>
    );
  }
  if (!url) {
    return <span className="inline-block h-24 w-40 animate-pulse rounded-lg bg-paper-surface-mid" />;
  }
  return (
    <img
      src={url}
      alt={alt || fileName}
      className="my-3 max-h-96 rounded-xl border border-paper-outline-soft object-contain shadow-sm"
    />
  );
}

function CodeBlock({
  language,
  code,
  startLine,
  endLine,
}: {
  language: string;
  code: string;
  startLine: number;
  endLine: number;
}) {
  const [copied, setCopied] = useState(false);
  const handleCopy = async () => {
    await navigator.clipboard.writeText(code);
    setCopied(true);
    setTimeout(() => setCopied(false), 1600);
  };
  return (
    <div
      data-source-line={startLine}
      data-source-end-line={endLine}
      className="my-4 overflow-hidden rounded-xl border"
      style={{ borderColor: 'var(--code-border)', backgroundColor: 'var(--code-bg)' }}
    >
      <div
        className="flex items-center justify-between border-b px-3.5 py-1.5 text-xs font-medium text-ink-subtle"
        style={{ borderColor: 'var(--code-border)', backgroundColor: 'var(--code-header)' }}
      >
        <span className="font-mono uppercase tracking-wider">{language || 'text'}</span>
        <button
          type="button"
          onClick={handleCopy}
          className="inline-flex items-center gap-1 rounded px-2 py-0.5 text-xs transition hover:bg-paper-surface-high"
          title="Copy code"
        >
          {copied ? <Check className="h-3.5 w-3.5 text-ink-primary" /> : <Copy className="h-3.5 w-3.5" />}
          {copied ? 'Copied' : 'Copy'}
        </button>
      </div>
      <pre className="overflow-x-auto p-4 font-mono text-[13px] leading-relaxed text-ink-text">
        <code>{code}</code>
      </pre>
    </div>
  );
}

function calloutMeta(kind: CalloutKind): { color: string; icon: ReactNode } {
  switch (kind) {
    case 'tip':
      return { color: '#1B7F5A', icon: <Lightbulb className="h-4 w-4 shrink-0" /> };
    case 'warning':
      return { color: '#B45309', icon: <AlertTriangle className="h-4 w-4 shrink-0" /> };
    case 'important':
      return { color: '#7C3AED', icon: <Sparkles className="h-4 w-4 shrink-0" /> };
    default:
      return { color: '#2563EB', icon: <Info className="h-4 w-4 shrink-0" /> };
  }
}

const INLINE_TOKEN_REGEX =
  /(!\[[^\]]*\]\([^)]+\)|\[[^\]]+\]\([^)]+\)|\[\[[^\]|]+(?:\|[^\]]+)?\]\]|`[^`]+`|\*\*[^*]+\*\*|~~[^~]+~~|\*[^*]+\*|#[a-zA-Z][a-zA-Z0-9_-]*)/g;

export function MarkdownView({
  markdown,
  existingTitles,
  onWikiLinkClick,
  onTagClick,
  onToggleTask,
}: MarkdownViewProps) {
  const blocks = parseMarkdownBlocks(markdown);

  const renderInline = (text: string, keyPrefix: string): ReactNode[] => {
    const parts = text.split(INLINE_TOKEN_REGEX);
    return parts.map((part, idx) => {
      const k = `${keyPrefix}-${idx}`;
      if (!part) return null;

      // Image
      const img = part.match(/^!\[([^\]]*)\]\(([^)]+)\)$/);
      if (img) {
        const [, alt, rawSrc] = img;
        const attName = extractAttachmentFileName(rawSrc);
        if (attName) return <AttachmentImage key={k} fileName={attName} alt={alt} />;
        if (isSafeUrl(rawSrc) && /^https?:/i.test(rawSrc.trim())) {
          return (
            <img
              key={k}
              src={rawSrc.trim()}
              alt={alt}
              className="my-3 max-h-96 rounded-xl border border-paper-outline-soft object-contain"
              loading="lazy"
            />
          );
        }
        return <span key={k} className="text-ink-subtle">[image: {alt || rawSrc}]</span>;
      }

      // Link
      const link = part.match(/^\[([^\]]+)\]\(([^)]+)\)$/);
      if (link) {
        const [, label, rawUrl] = link;
        if (!isSafeUrl(rawUrl)) return <span key={k}>{label}</span>;
        return (
          <a
            key={k}
            href={rawUrl.trim()}
            target="_blank"
            rel="noopener noreferrer"
            className="font-medium text-ink-primary underline decoration-ink-primary/40 underline-offset-2 hover:decoration-ink-primary"
          >
            {label}
          </a>
        );
      }

      // Wiki-link
      const wiki = part.match(/^\[\[([^\]|]+)(?:\|([^\]]+))?\]\]$/);
      if (wiki) {
        const target = wiki[1].trim();
        const label = (wiki[2] ?? target).trim();
        const resolved = existingTitles.has(target.toLowerCase());
        return (
          <button
            key={k}
            type="button"
            onClick={() => onWikiLinkClick(target)}
            className="mx-0.5 inline rounded px-1.5 py-0.5 text-[0.93em] font-medium transition hover:opacity-85"
            style={{
              color: resolved ? 'var(--wiki-resolved)' : 'var(--wiki-unresolved)',
              backgroundColor: resolved ? 'var(--wiki-resolved-bg)' : 'var(--wiki-unresolved-bg)',
            }}
            title={resolved ? `Open "${target}"` : `Create "${target}"`}
          >
            {label}
          </button>
        );
      }

      // Inline code
      if (part.startsWith('`') && part.endsWith('`') && part.length >= 2) {
        return (
          <code
            key={k}
            className="rounded px-1.5 py-0.5 font-mono text-[0.88em]"
            style={{ backgroundColor: 'var(--code-bg)' }}
          >
            {part.slice(1, -1)}
          </code>
        );
      }

      // Bold
      if (part.startsWith('**') && part.endsWith('**') && part.length >= 4) {
        return <strong key={k} className="font-semibold">{part.slice(2, -2)}</strong>;
      }

      // Strikethrough
      if (part.startsWith('~~') && part.endsWith('~~') && part.length >= 4) {
        return <del key={k} className="text-ink-subtle line-through">{part.slice(2, -2)}</del>;
      }

      // Italic
      if (part.startsWith('*') && part.endsWith('*') && part.length >= 2) {
        return <em key={k} className="italic">{part.slice(1, -1)}</em>;
      }

      // Tag
      if (part.startsWith('#') && /^#[a-zA-Z][a-zA-Z0-9_-]*$/.test(part)) {
        const tag = part.slice(1);
        return (
          <button
            key={k}
            type="button"
            onClick={() => onTagClick?.(tag)}
            className="mx-0.5 inline rounded-full bg-paper-surface-mid px-2 py-0.5 text-[0.82em] font-medium text-ink-secondary transition hover:bg-paper-surface-high"
          >
            {part}
          </button>
        );
      }

      return <span key={k}>{part}</span>;
    });
  };

  if (blocks.length === 0) {
    return (
      <p className="italic text-ink-subtle">
        Start writing Markdown on the left to see a live preview here.
      </p>
    );
  }

  return (
    <div className="space-y-3 text-[15.5px] leading-[1.68] text-ink-text">
      {blocks.map((block, i) => {
        switch (block.type) {
          case 'heading': {
            const cls =
              block.level === 1
                ? 'font-display text-3xl font-semibold tracking-tight pt-3 pb-1 text-ink-text'
                : block.level === 2
                  ? 'font-display text-2xl font-semibold tracking-tight pt-3 pb-0.5 text-ink-text'
                  : block.level === 3
                    ? 'font-display text-xl font-semibold pt-2 text-ink-text'
                    : 'font-sans text-base font-semibold pt-2 text-ink-text';
            const Tag = `h${Math.min(6, Math.max(1, block.level))}` as
              | 'h1'
              | 'h2'
              | 'h3'
              | 'h4'
              | 'h5'
              | 'h6';
            return (
              <Tag
                key={i}
                data-source-line={block.startLine}
                data-source-end-line={block.endLine}
                className={cls}
              >
                {renderInline(block.text, `h-${i}`)}
              </Tag>
            );
          }
          case 'paragraph':
            return (
              <p key={i} data-source-line={block.startLine} data-source-end-line={block.endLine}>
                {renderInline(block.text, `p-${i}`)}
              </p>
            );
          case 'blockquote':
            return (
              <blockquote
                key={i}
                data-source-line={block.startLine}
                data-source-end-line={block.endLine}
                className="border-l-[3px] border-ink-primary pl-4 italic text-ink-subtle"
              >
                {renderInline(block.text, `bq-${i}`)}
              </blockquote>
            );
          case 'callout': {
            const meta = calloutMeta(block.kind);
            return (
              <div
                key={i}
                data-source-line={block.startLine}
                data-source-end-line={block.endLine}
                className="my-3 rounded-xl border-l-4 bg-paper-surface-low px-4 py-3"
                style={{ borderLeftColor: meta.color }}
              >
                <div
                  className="flex items-center gap-2 text-sm font-semibold"
                  style={{ color: meta.color }}
                >
                  {meta.icon}
                  <span>{block.title}</span>
                </div>
                {block.body && (
                  <p className="mt-1 text-sm leading-relaxed text-ink-text">
                    {renderInline(block.body, `co-${i}`)}
                  </p>
                )}
              </div>
            );
          }
          case 'code':
            return (
              <CodeBlock
                key={i}
                language={block.language}
                code={block.code}
                startLine={block.startLine}
                endLine={block.endLine}
              />
            );
          case 'hr':
            return (
              <hr
                key={i}
                data-source-line={block.startLine}
                data-source-end-line={block.endLine}
                className="my-5 border-paper-outline-soft"
              />
            );
          case 'list': {
            const ListTag = block.ordered ? 'ol' : 'ul';
            return (
              <ListTag
                key={i}
                data-source-line={block.startLine}
                data-source-end-line={block.endLine}
                className={block.ordered ? 'list-decimal space-y-1.5 pl-6' : 'space-y-1.5 pl-5'}
              >
                {block.items.map((item, j) => {
                  if (item.checked !== null) {
                    return (
                      <li key={j} className="-ml-5 flex list-none items-start gap-2.5">
                        <button
                          type="button"
                          onClick={() => onToggleTask?.(item.lineIndex)}
                          className="mt-1 flex h-[18px] w-[18px] shrink-0 items-center justify-center rounded border transition"
                          style={{
                            borderColor: item.checked ? 'var(--primary)' : 'var(--outline)',
                            backgroundColor: item.checked ? 'var(--primary)' : 'transparent',
                            color: 'var(--on-primary)',
                          }}
                          aria-label={item.checked ? 'Mark incomplete' : 'Mark complete'}
                        >
                          {item.checked && <Check className="h-3 w-3 stroke-[3]" />}
                        </button>
                        <span
                          className={
                            item.checked ? 'text-ink-subtle line-through' : 'text-ink-text'
                          }
                        >
                          {renderInline(item.text, `li-${i}-${j}`)}
                        </span>
                      </li>
                    );
                  }
                  return (
                    <li key={j} className={block.ordered ? '' : 'list-disc'}>
                      {renderInline(item.text, `li-${i}-${j}`)}
                    </li>
                  );
                })}
              </ListTag>
            );
          }
          case 'table':
            return (
              <div
                key={i}
                data-source-line={block.startLine}
                data-source-end-line={block.endLine}
                className="my-4 overflow-x-auto rounded-xl border border-paper-outline-soft"
              >
                <table className="w-full border-collapse text-left text-sm">
                  <thead className="bg-paper-surface-mid">
                    <tr>
                      {block.headers.map((h, hi) => (
                        <th key={hi} className="border-b border-paper-outline-soft px-3.5 py-2 font-semibold">
                          {renderInline(h, `th-${i}-${hi}`)}
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {block.rows.map((row, ri) => (
                      <tr key={ri} className="border-b border-paper-outline-soft last:border-none">
                        {row.map((cell, ci) => (
                          <td key={ci} className="px-3.5 py-2">
                            {renderInline(cell, `td-${i}-${ri}-${ci}`)}
                          </td>
                        ))}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            );
        }
      })}
    </div>
  );
}
