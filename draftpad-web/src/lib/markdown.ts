import type { NoteRecord } from './types';

export type CalloutKind = 'note' | 'tip' | 'warning' | 'important';

export type BlockNode = (
  | { type: 'heading'; level: number; text: string }
  | { type: 'paragraph'; text: string }
  | { type: 'blockquote'; text: string }
  | { type: 'callout'; kind: CalloutKind; title: string; body: string }
  | { type: 'code'; language: string; code: string }
  | { type: 'hr' }
  | { type: 'list'; ordered: boolean; items: ListItem[] }
  | { type: 'table'; headers: string[]; rows: string[][] }
) & { startLine: number; endLine: number };

export interface ListItem {
  text: string;
  lineIndex: number;
  checked: boolean | null; // null = regular list item, true/false = task checkbox
}

export interface TaskEntry {
  noteSyncId: string;
  noteTitle: string;
  collection: string;
  lineIndex: number;
  text: string;
  checked: boolean;
}

export interface TaskSummary {
  total: number;
  completed: number;
  percent: number;
}

export interface GraphData {
  nodes: Array<{ id: string; title: string; collection: string; linkCount: number; isPinned: boolean }>;
  edges: Array<{ source: string; target: string }>;
}

const CALLOUT_REGEX = /^\[!(NOTE|TIP|WARNING|IMPORTANT)\]\s*(.*)$/i;
const CHECKBOX_REGEX = /^(\s*[-*+]\s+)\[([ xX])\]\s+(.*)$/;
const BULLET_REGEX = /^(\s*[-*+]\s+)(.*)$/;
const ORDERED_REGEX = /^(\s*\d+\.\s+)(.*)$/;
const WIKI_LINK_REGEX = /\[\[([^\]|]+)(?:\|([^\]]+))?\]\]/g;
const TAG_REGEX = /(^|\s)#([a-zA-Z][a-zA-Z0-9_-]*)/g;

export function parseMarkdownBlocks(markdown: string): BlockNode[] {
  const lines = markdown.replace(/\r\n/g, '\n').split('\n');
  const blocks: BlockNode[] = [];
  let i = 0;

  while (i < lines.length) {
    const line = lines[i];

    // Blank line
    if (!line.trim()) {
      i++;
      continue;
    }

    // Fenced code block
    const fence = line.match(/^```(\w*)\s*$/);
    if (fence) {
      const startLine = i;
      const lang = fence[1] || 'text';
      const codeLines: string[] = [];
      i++;
      while (i < lines.length && !/^```\s*$/.test(lines[i])) {
        codeLines.push(lines[i]);
        i++;
      }
      if (i < lines.length) i++;
      blocks.push({ type: 'code', language: lang, code: codeLines.join('\n'), startLine, endLine: Math.max(startLine, i - 1) });
      continue;
    }

    // Horizontal rule
    if (/^\s*([-*_]){3,}\s*$/.test(line)) {
      blocks.push({ type: 'hr', startLine: i, endLine: i });
      i++;
      continue;
    }

    // Heading
    const heading = line.match(/^(#{1,6})\s+(.+)$/);
    if (heading) {
      blocks.push({ type: 'heading', level: heading[1].length, text: heading[2].trim(), startLine: i, endLine: i });
      i++;
      continue;
    }

    // Blockquote / Callout
    if (/^\s*>\s?/.test(line)) {
      const startLine = i;
      const quoteLines: string[] = [];
      while (i < lines.length && /^\s*>\s?/.test(lines[i])) {
        quoteLines.push(lines[i].replace(/^\s*>\s?/, ''));
        i++;
      }
      const endLine = Math.max(startLine, i - 1);
      const first = quoteLines[0]?.trim() ?? '';
      const calloutMatch = CALLOUT_REGEX.exec(first);
      if (calloutMatch) {
        const kind = calloutMatch[1].toLowerCase() as CalloutKind;
        const customTitle = calloutMatch[2].trim();
        const title = customTitle || kind.charAt(0).toUpperCase() + kind.slice(1);
        blocks.push({
          type: 'callout',
          kind,
          title,
          body: quoteLines.slice(1).join('\n').trim(),
          startLine,
          endLine,
        });
      } else {
        blocks.push({ type: 'blockquote', text: quoteLines.join('\n').trim(), startLine, endLine });
      }
      continue;
    }

    // Table
    if (
      line.includes('|') &&
      i + 1 < lines.length &&
      /^\s*\|?[\s:|-]+\|[\s:|-]*$/.test(lines[i + 1])
    ) {
      const startLine = i;
      const parseRow = (row: string) =>
        row
          .trim()
          .replace(/^\|/, '')
          .replace(/\|$/, '')
          .split('|')
          .map((c) => c.trim());
      const headers = parseRow(line);
      i += 2;
      const rows: string[][] = [];
      while (i < lines.length && lines[i].includes('|') && lines[i].trim()) {
        rows.push(parseRow(lines[i]));
        i++;
      }
      blocks.push({ type: 'table', headers, rows, startLine, endLine: Math.max(startLine, i - 1) });
      continue;
    }

    // Unordered list / Checklist
    if (CHECKBOX_REGEX.test(line) || BULLET_REGEX.test(line)) {
      const startLine = i;
      const items: ListItem[] = [];
      while (i < lines.length) {
        const cb = CHECKBOX_REGEX.exec(lines[i]);
        if (cb) {
          items.push({ text: cb[3], lineIndex: i, checked: cb[2].toLowerCase() === 'x' });
          i++;
          continue;
        }
        const b = BULLET_REGEX.exec(lines[i]);
        if (b) {
          items.push({ text: b[2], lineIndex: i, checked: null });
          i++;
          continue;
        }
        break;
      }
      blocks.push({ type: 'list', ordered: false, items, startLine, endLine: Math.max(startLine, i - 1) });
      continue;
    }

    // Ordered list
    if (ORDERED_REGEX.test(line)) {
      const startLine = i;
      const items: ListItem[] = [];
      while (i < lines.length) {
        const ord = ORDERED_REGEX.exec(lines[i]);
        if (!ord) break;
        items.push({ text: ord[2], lineIndex: i, checked: null });
        i++;
      }
      blocks.push({ type: 'list', ordered: true, items, startLine, endLine: Math.max(startLine, i - 1) });
      continue;
    }

    // Paragraph
    const startLine = i;
    const paraLines: string[] = [];
    while (
      i < lines.length &&
      lines[i].trim() &&
      !/^```/.test(lines[i]) &&
      !/^(#{1,6})\s+/.test(lines[i]) &&
      !/^\s*>\s?/.test(lines[i]) &&
      !/^\s*([-*_]){3,}\s*$/.test(lines[i]) &&
      !CHECKBOX_REGEX.test(lines[i]) &&
      !BULLET_REGEX.test(lines[i]) &&
      !ORDERED_REGEX.test(lines[i])
    ) {
      paraLines.push(lines[i]);
      i++;
    }
    blocks.push({ type: 'paragraph', text: paraLines.join(' '), startLine, endLine: Math.max(startLine, i - 1) });
  }

  return blocks;
}

export function isSafeUrl(raw: string): boolean {
  const trimmed = raw.trim();
  if (!trimmed) return false;
  if (/^(https?:|mailto:)/i.test(trimmed)) return true;
  if (trimmed.startsWith('draftpad://') || trimmed.startsWith('_attachments/')) return true;
  // Bare local attachment file name
  if (/^[a-zA-Z0-9._-]+\.(jpg|jpeg|png|webp)$/i.test(trimmed)) return true;
  return false;
}

export function extractAttachmentFileName(src: string): string | null {
  const trimmed = src.trim();
  if (trimmed.startsWith('_attachments/')) return trimmed.slice('_attachments/'.length);
  if (trimmed.startsWith('draftpad://attachment/')) {
    return trimmed.slice('draftpad://attachment/'.length);
  }
  if (/^[a-zA-Z0-9._-]+\.(jpg|jpeg|png|webp)$/i.test(trimmed)) return trimmed;
  return null;
}

export function toggleChecklistLine(markdown: string, lineIndex: number): string {
  const lines = markdown.replace(/\r\n/g, '\n').split('\n');
  if (lineIndex < 0 || lineIndex >= lines.length) return markdown;
  const match = CHECKBOX_REGEX.exec(lines[lineIndex]);
  if (!match) return markdown;
  const nextMark = match[2].toLowerCase() === 'x' ? ' ' : 'x';
  lines[lineIndex] = `${match[1]}[${nextMark}] ${match[3]}`;
  return lines.join('\n');
}

export function extractTasksFromNote(note: NoteRecord): TaskEntry[] {
  const lines = note.content.replace(/\r\n/g, '\n').split('\n');
  const tasks: TaskEntry[] = [];
  let inCode = false;
  for (let i = 0; i < lines.length; i++) {
    if (/^```/.test(lines[i])) {
      inCode = !inCode;
      continue;
    }
    if (inCode) continue;
    const match = CHECKBOX_REGEX.exec(lines[i]);
    if (match) {
      tasks.push({
        noteSyncId: note.syncId,
        noteTitle: note.title,
        collection: note.collection,
        lineIndex: i,
        text: match[3],
        checked: match[2].toLowerCase() === 'x',
      });
    }
  }
  return tasks;
}

export function computeTaskSummary(content: string): TaskSummary {
  const lines = content.replace(/\r\n/g, '\n').split('\n');
  let total = 0;
  let completed = 0;
  let inCode = false;
  for (const line of lines) {
    if (/^```/.test(line)) {
      inCode = !inCode;
      continue;
    }
    if (inCode) continue;
    const m = CHECKBOX_REGEX.exec(line);
    if (m) {
      total++;
      if (m[2].toLowerCase() === 'x') completed++;
    }
  }
  return { total, completed, percent: total === 0 ? 0 : Math.round((completed / total) * 100) };
}

export function extractWikiLinks(markdown: string): string[] {
  const links = new Set<string>();
  WIKI_LINK_REGEX.lastIndex = 0;
  let match: RegExpExecArray | null;
  while ((match = WIKI_LINK_REGEX.exec(markdown)) !== null) {
    const target = match[1].trim();
    if (target) links.add(target);
  }
  return Array.from(links);
}

export function extractTags(markdown: string): string[] {
  const tags = new Set<string>();
  const withoutCode = markdown.replace(/```[\s\S]*?```/g, '');
  TAG_REGEX.lastIndex = 0;
  let match: RegExpExecArray | null;
  while ((match = TAG_REGEX.exec(withoutCode)) !== null) {
    tags.add(match[2].toLowerCase());
  }
  return Array.from(tags);
}

export function buildBacklinks(targetTitle: string, notes: NoteRecord[], excludeSyncId?: string): NoteRecord[] {
  const needle = targetTitle.trim().toLowerCase();
  if (!needle) return [];
  return notes.filter((n) => {
    if (n.syncId === excludeSyncId) return false;
    return extractWikiLinks(n.content).some((l) => l.toLowerCase() === needle);
  });
}

export function buildGraphData(notes: NoteRecord[]): GraphData {
  const byTitle = new Map<string, NoteRecord>();
  for (const n of notes) {
    byTitle.set(n.title.trim().toLowerCase(), n);
  }
  const edgeSet = new Set<string>();
  const edges: Array<{ source: string; target: string }> = [];
  const degree = new Map<string, number>();

  for (const n of notes) {
    const targets = extractWikiLinks(n.content);
    for (const t of targets) {
      const target = byTitle.get(t.toLowerCase());
      if (!target || target.syncId === n.syncId) continue;
      const key = `${n.syncId}->${target.syncId}`;
      if (edgeSet.has(key)) continue;
      edgeSet.add(key);
      edges.push({ source: n.syncId, target: target.syncId });
      degree.set(n.syncId, (degree.get(n.syncId) ?? 0) + 1);
      degree.set(target.syncId, (degree.get(target.syncId) ?? 0) + 1);
    }
  }

  return {
    nodes: notes.map((n) => ({
      id: n.syncId,
      title: n.title,
      collection: n.collection,
      linkCount: degree.get(n.syncId) ?? 0,
      isPinned: n.isPinned,
    })),
    edges,
  };
}

export function applyTemplateVariables(templateContent: string, title: string): string {
  const now = new Date();
  const dateStr = now.toISOString().slice(0, 10);
  const timeStr = now.toTimeString().slice(0, 5);
  return templateContent
    .replaceAll('{{date}}', dateStr)
    .replaceAll('{{time}}', timeStr)
    .replaceAll('{{title}}', title || 'Untitled Note');
}

export function extractExcerpt(markdown: string, maxLen = 110): string {
  const plain = markdown
    .replace(/```[\s\S]*?```/g, ' ')
    .replace(/!\[[^\]]*\]\([^)]*\)/g, ' ')
    .replace(/\[\[([^\]|]+)(?:\|([^\]]+))?\]\]/g, (_, target: string, alias?: string) => alias || target)
    .replace(/[#>*_`~-]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
  return plain.length > maxLen ? `${plain.slice(0, maxLen).trim()}…` : plain;
}

function escapeHtml(raw: string): string {
  return raw
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

/** Safe standalone HTML export with strict escaping (zero raw HTML injection). */
export function exportNoteToSafeHtml(note: NoteRecord): string {
  const blocks = parseMarkdownBlocks(note.content);
  const renderInline = (text: string) => {
    let html = escapeHtml(text);
    html = html.replace(/`([^`]+)`/g, '<code>$1</code>');
    html = html.replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>');
    html = html.replace(/\*([^*]+)\*/g, '<em>$1</em>');
    html = html.replace(/~~([^~]+)~~/g, '<del>$1</del>');
    html = html.replace(/\[\[([^\]|]+)(?:\|([^\]]+))?\]\]/g, (_, target: string, alias?: string) => {
      return `<span class="wiki">${escapeHtml(alias || target)}</span>`;
    });
    html = html.replace(/\[([^\]]+)\]\(([^)]+)\)/g, (_, label: string, url: string) => {
      if (!isSafeUrl(url)) return escapeHtml(label);
      return `<a href="${escapeHtml(url)}" rel="noopener noreferrer" target="_blank">${escapeHtml(label)}</a>`;
    });
    return html;
  };

  const body = blocks
    .map((b) => {
      switch (b.type) {
        case 'heading':
          return `<h${b.level}>${renderInline(b.text)}</h${b.level}>`;
        case 'paragraph':
          return `<p>${renderInline(b.text)}</p>`;
        case 'blockquote':
          return `<blockquote>${renderInline(b.text)}</blockquote>`;
        case 'callout':
          return `<div class="callout ${escapeHtml(b.kind)}"><strong>${escapeHtml(b.title)}</strong><p>${renderInline(b.body)}</p></div>`;
        case 'code':
          return `<pre><code class="lang-${escapeHtml(b.language)}">${escapeHtml(b.code)}</code></pre>`;
        case 'hr':
          return '<hr />';
        case 'list': {
          const tag = b.ordered ? 'ol' : 'ul';
          const items = b.items
            .map((item) => {
              if (item.checked !== null) {
                const box = item.checked ? '☑' : '☐';
                return `<li class="task">${box} ${renderInline(item.text)}</li>`;
              }
              return `<li>${renderInline(item.text)}</li>`;
            })
            .join('');
          return `<${tag}>${items}</${tag}>`;
        }
        case 'table': {
          const head = `<tr>${b.headers.map((h) => `<th>${renderInline(h)}</th>`).join('')}</tr>`;
          const rows = b.rows
            .map((r) => `<tr>${r.map((c) => `<td>${renderInline(c)}</td>`).join('')}</tr>`)
            .join('');
          return `<table><thead>${head}</thead><tbody>${rows}</tbody></table>`;
        }
      }
    })
    .join('\n');

  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width,initial-scale=1" />
<title>${escapeHtml(note.title)}</title>
<style>
  body { font-family: "Plus Jakarta Sans", system-ui, sans-serif; background: #F7F5F0; color: #1C1F22; max-width: 760px; margin: 2rem auto; padding: 0 1.5rem; line-height: 1.65; }
  h1, h2, h3 { font-family: "Fraunces", Georgia, serif; color: #1E5255; }
  pre { background: #F0EDE6; border: 1px solid #D5CFC3; border-radius: 10px; padding: 1rem; overflow-x: auto; font-family: "JetBrains Mono", monospace; font-size: 0.9rem; }
  code { background: #F0EDE6; padding: 0.15rem 0.35rem; border-radius: 4px; font-family: "JetBrains Mono", monospace; font-size: 0.9em; }
  blockquote { border-left: 3px solid #1E5255; padding-left: 1rem; color: #51585F; margin-left: 0; }
  .callout { border-left: 4px solid #1E5255; background: #EDEAE2; padding: 0.85rem 1rem; border-radius: 8px; margin: 1rem 0; }
  .callout.warning { border-left-color: #B45309; }
  .callout.tip { border-left-color: #1B7F5A; }
  .callout.important { border-left-color: #7C3AED; }
  .wiki { background: rgba(30,82,85,0.12); color: #1B5558; padding: 0.05rem 0.35rem; border-radius: 4px; }
  table { border-collapse: collapse; width: 100%; margin: 1rem 0; }
  th, td { border: 1px solid #D2CEC3; padding: 0.5rem 0.75rem; text-align: left; }
  th { background: #EDEAE2; }
  li.task { list-style: none; margin-left: -1.1rem; }
</style>
</head>
<body>
<article>
<h1>${escapeHtml(note.title)}</h1>
<p style="color:#51585F;font-size:0.85rem;">${escapeHtml(note.collection)}</p>
${body}
</article>
</body>
</html>`;
}
