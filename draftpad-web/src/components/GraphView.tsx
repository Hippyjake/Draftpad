import { useMemo, useState } from 'react';
import { buildGraphData } from '../lib/markdown';
import type { NoteRecord } from '../lib/types';

interface GraphViewProps {
  notes: NoteRecord[];
  onOpenNote: (syncId: string) => void;
}

export function GraphView({ notes, onOpenNote }: GraphViewProps) {
  const [hoveredId, setHoveredId] = useState<string | null>(null);
  const graph = useMemo(() => buildGraphData(notes), [notes]);

  const width = 820;
  const height = 520;
  const cx = width / 2;
  const cy = height / 2;

  const positioned = useMemo(() => {
    const count = graph.nodes.length || 1;
    const radius = Math.min(width, height) * 0.36;
    return graph.nodes.map((node, i) => {
      const angle = (i / count) * Math.PI * 2 - Math.PI / 2;
      const ringScale = node.linkCount > 0 ? 0.72 : 1.05;
      return {
        ...node,
        x: cx + Math.cos(angle) * radius * (count <= 2 ? 0.5 : ringScale),
        y: cy + Math.sin(angle) * radius * (count <= 2 ? 0.5 : ringScale),
      };
    });
  }, [graph.nodes]);

  const nodeById = useMemo(() => new Map(positioned.map((n) => [n.id, n])), [positioned]);

  if (notes.length === 0) {
    return (
      <div className="flex h-full items-center justify-center p-10 text-ink-subtle">
        Create a few notes with [[WikiLinks]] to visualize connections.
      </div>
    );
  }

  return (
    <div className="flex h-full flex-col gap-4 p-6">
      <div className="flex items-end justify-between">
        <div>
          <h1 className="font-display text-3xl font-semibold text-ink-text">Knowledge Graph</h1>
          <p className="mt-1 text-sm text-ink-subtle">
            {graph.nodes.length} notes · {graph.edges.length} wiki-links. Click any node to open it.
          </p>
        </div>
      </div>

      <div className="flex-1 overflow-hidden rounded-2xl border border-paper-outline-soft bg-paper-surface shadow-sm">
        <svg viewBox={`0 0 ${width} ${height}`} className="h-full w-full">
          {graph.edges.map((edge, idx) => {
            const s = nodeById.get(edge.source);
            const t = nodeById.get(edge.target);
            if (!s || !t) return null;
            const highlighted = hoveredId === s.id || hoveredId === t.id;
            return (
              <line
                key={idx}
                x1={s.x}
                y1={s.y}
                x2={t.x}
                y2={t.y}
                stroke={highlighted ? 'var(--primary)' : 'var(--outline-soft)'}
                strokeWidth={highlighted ? 2.4 : 1.4}
                opacity={hoveredId && !highlighted ? 0.25 : 0.9}
              />
            );
          })}

          {positioned.map((node) => {
            const isHovered = hoveredId === node.id;
            const r = Math.min(26, 13 + node.linkCount * 3);
            return (
              <g
                key={node.id}
                transform={`translate(${node.x}, ${node.y})`}
                className="cursor-pointer"
                onMouseEnter={() => setHoveredId(node.id)}
                onMouseLeave={() => setHoveredId(null)}
                onClick={() => onOpenNote(node.id)}
              >
                <circle
                  r={r}
                  fill={
                    isHovered
                      ? 'var(--primary)'
                      : node.linkCount > 0
                        ? 'var(--primary-container)'
                        : 'var(--surface-mid)'
                  }
                  stroke={isHovered || node.linkCount > 0 ? 'var(--primary)' : 'var(--outline)'}
                  strokeWidth={isHovered ? 2.5 : 1.5}
                />
                <text
                  y={r + 16}
                  textAnchor="middle"
                  fill="var(--text)"
                  fontSize="12"
                  fontWeight={isHovered ? 600 : 500}
                >
                  {node.title.length > 22 ? `${node.title.slice(0, 21)}…` : node.title}
                </text>
              </g>
            );
          })}
        </svg>
      </div>
    </div>
  );
}
