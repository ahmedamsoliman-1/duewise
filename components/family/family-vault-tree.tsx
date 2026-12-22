"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { hierarchy, tree, type HierarchyPointNode } from "d3-hierarchy";
import { linkHorizontal } from "d3-shape";
import { FileText, Maximize2, Milestone, Minus, Plus, Users } from "lucide-react";
import { cn } from "@/lib/utils";
import { collectNodeIds, type VaultNode } from "./tree-model";

type Size = { width: number; height: number };
type Transform = { x: number; y: number; k: number };

type NodeShape = { w: number; h: number };

const ROW = 78;
const COL = 310;
const MIN_ZOOM = 0.3;
const MAX_ZOOM = 2;
const PAD = 36;

function shapeFor(node: VaultNode): NodeShape {
  switch (node.kind) {
    case "root":
      return { w: 210, h: 62 };
    case "member":
      return { w: 250, h: 66 };
    case "branch":
      return { w: 176, h: 44 };
    case "group":
      return { w: 190, h: 42 };
    default:
      return { w: 250, h: 54 };
  }
}

function truncate(value: string, max: number) {
  return value.length > max ? `${value.slice(0, max - 1)}…` : value;
}

function initials(name: string) {
  return (
    name
      .split(" ")
      .filter(Boolean)
      .slice(0, 2)
      .map((part) => part[0]?.toUpperCase())
      .join("") || "?"
  );
}

const dotTones: Record<string, string> = {
  expired: "fill-red-500",
  expiring: "fill-amber-500",
  valid: "fill-emerald-500",
  none: "fill-ink/30"
};

function statusText(node: VaultNode) {
  if (node.expiryState === "expired") return "fill-red-600 dark:fill-red-300";
  if (node.expiryState === "expiring") return "fill-amber-600 dark:fill-amber-300";
  return "fill-muted";
}

export function FamilyVaultTree({
  root,
  selectedId,
  onSelect
}: {
  root: VaultNode;
  selectedId?: string;
  onSelect: (node: VaultNode | null) => void;
}) {
  const containerRef = useRef<HTMLDivElement>(null);
  const [size, setSize] = useState<Size>({ width: 0, height: 0 });
  const [transform, setTransform] = useState<Transform>({ x: PAD, y: PAD, k: 1 });
  const [collapsed, setCollapsed] = useState<Set<string>>(new Set());
  const dragRef = useRef<{ x: number; y: number; tx: number; ty: number } | null>(null);

  const branchAndGroupIds = useMemo(() => collectNodeIds(root).filter((id) => id !== "root" && !id.startsWith("person:")), [root]);

  const documentCount = useMemo(() => {
    const count = (node: VaultNode): number => (node.kind === "document" ? 1 : 0) + (node.children ?? []).reduce((sum, child) => sum + count(child), 0);
    return count(root);
  }, [root]);

  // Small vaults open fully expanded; larger vaults open on people to stay readable.
  useEffect(() => {
    setCollapsed(documentCount > 12 ? new Set(branchAndGroupIds) : new Set());
  }, [root, documentCount, branchAndGroupIds]);

  const layout = useMemo(() => {
    const data = hierarchy<VaultNode>(root, (node) => (collapsed.has(node.id) ? undefined : node.children));
    const positioned = tree<VaultNode>().nodeSize([ROW, COL])(data);
    const byId = new Map<string, string>();
    positioned.each((node) => {
      for (const child of node.children ?? []) byId.set(child.data.id, node.data.id);
    });
    return { root: positioned, nodes: positioned.descendants(), links: positioned.links(), parents: byId };
  }, [root, collapsed]);

  const fit = useCallback(() => {
    if (!size.width || !size.height || layout.nodes.length === 0) return;
    let minX = Infinity;
    let maxX = -Infinity;
    let minY = Infinity;
    let maxY = -Infinity;
    for (const node of layout.nodes) {
      const { w, h } = shapeFor(node.data);
      minY = Math.min(minY, node.y);
      maxY = Math.max(maxY, node.y + w);
      minX = Math.min(minX, node.x - h / 2);
      maxX = Math.max(maxX, node.x + h / 2);
    }
    const contentW = Math.max(maxY - minY, 1);
    const contentH = Math.max(maxX - minX, 1);
    const k = Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, Math.min((size.width - PAD * 2) / contentW, (size.height - PAD * 2) / contentH)));
    setTransform({
      k,
      x: (size.width - contentW * k) / 2 - minY * k,
      y: (size.height - contentH * k) / 2 - minX * k
    });
  }, [layout, size]);

  // Refit whenever the structure or viewport changes; manual pan/zoom survives until then.
  useEffect(() => {
    fit();
  }, [fit]);

  useEffect(() => {
    const element = containerRef.current;
    if (!element) return;
    const observer = new ResizeObserver((entries) => {
      const box = entries[0]?.contentRect;
      if (box) setSize({ width: box.width, height: box.height });
    });
    observer.observe(element);
    return () => observer.disconnect();
  }, []);

  const zoomAt = useCallback((px: number, py: number, factor: number) => {
    setTransform((previous) => {
      const k = Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, previous.k * factor));
      const scale = k / previous.k;
      return { k, x: px - (px - previous.x) * scale, y: py - (py - previous.y) * scale };
    });
  }, []);

  useEffect(() => {
    const element = containerRef.current;
    if (!element) return;
    const onWheel = (event: WheelEvent) => {
      event.preventDefault();
      const rect = element.getBoundingClientRect();
      zoomAt(event.clientX - rect.left, event.clientY - rect.top, Math.exp(-event.deltaY * 0.0018));
    };
    element.addEventListener("wheel", onWheel, { passive: false });
    return () => element.removeEventListener("wheel", onWheel);
  }, [zoomAt]);

  const link = useMemo(
    () =>
      linkHorizontal<{ source: { x: number; y: number }; target: { x: number; y: number } }, { x: number; y: number }>()
        .x((point) => point.x)
        .y((point) => point.y),
    []
  );

  const selectedAncestors = useMemo(() => {
    const ids = new Set<string>();
    if (!selectedId) return ids;
    let current: string | undefined = selectedId;
    while (current) {
      ids.add(current);
      current = layout.parents.get(current);
    }
    return ids;
  }, [layout, selectedId]);

  function toggle(id: string) {
    setCollapsed((previous) => {
      const next = new Set(previous);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  function activate(node: HierarchyPointNode<VaultNode>) {
    const data = node.data;
    if (data.kind === "branch" || data.kind === "group") {
      toggle(data.id);
      return;
    }
    onSelect(data);
  }

  function onPointerDown(event: React.PointerEvent<HTMLDivElement>) {
    if ((event.target as Element).closest("[data-node]")) return;
    (event.currentTarget as HTMLDivElement).setPointerCapture(event.pointerId);
    dragRef.current = { x: event.clientX, y: event.clientY, tx: transform.x, ty: transform.y };
  }

  function onPointerMove(event: React.PointerEvent<HTMLDivElement>) {
    const drag = dragRef.current;
    if (!drag) return;
    setTransform((previous) => ({ ...previous, x: drag.tx + event.clientX - drag.x, y: drag.ty + event.clientY - drag.y }));
  }

  function endDrag() {
    dragRef.current = null;
  }

  const hasItems = root.children !== undefined && root.children.length > 0;
  const linkTone = "stroke-line";

  return (
    <div className="relative">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-line bg-panel/40 px-4 py-3 sm:px-5">
        <div className="flex flex-wrap items-center gap-2 text-xs text-muted">
          <span className="inline-flex items-center gap-1.5 rounded-full bg-surface px-2.5 py-1 ring-1 ring-line">
            <span className="h-2 w-2 rounded-full bg-red-500" /> Expired
          </span>
          <span className="inline-flex items-center gap-1.5 rounded-full bg-surface px-2.5 py-1 ring-1 ring-line">
            <span className="h-2 w-2 rounded-full bg-amber-500" /> Expires within 60 days
          </span>
          <span className="inline-flex items-center gap-1.5 rounded-full bg-surface px-2.5 py-1 ring-1 ring-line">
            <FileText className="h-3 w-3 text-brand" /> Document
          </span>
          <span className="inline-flex items-center gap-1.5 rounded-full bg-surface px-2.5 py-1 ring-1 ring-line">
            <Milestone className="h-3 w-3 text-violet-500" /> Life event
          </span>
        </div>
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            onClick={() => setCollapsed(new Set(branchAndGroupIds))}
            className="rounded-lg px-2.5 py-1.5 text-xs font-semibold text-ink/70 transition-colors hover:bg-ink/[0.05] hover:text-ink"
          >
            Collapse to people
          </button>
          <button
            type="button"
            onClick={() => setCollapsed(new Set())}
            className="rounded-lg px-2.5 py-1.5 text-xs font-semibold text-ink/70 transition-colors hover:bg-ink/[0.05] hover:text-ink"
          >
            Expand all
          </button>
          <span className="mx-1 h-5 w-px bg-line" />
          <button
            type="button"
            aria-label="Zoom out"
            onClick={() => zoomAt(size.width / 2, size.height / 2, 0.8)}
            className="grid h-8 w-8 place-items-center rounded-lg border border-line bg-surface text-ink/70 hover:text-ink"
          >
            <Minus className="h-4 w-4" />
          </button>
          <span className="w-11 text-center text-xs font-semibold text-muted">{Math.round(transform.k * 100)}%</span>
          <button
            type="button"
            aria-label="Zoom in"
            onClick={() => zoomAt(size.width / 2, size.height / 2, 1.25)}
            className="grid h-8 w-8 place-items-center rounded-lg border border-line bg-surface text-ink/70 hover:text-ink"
          >
            <Plus className="h-4 w-4" />
          </button>
          <button
            type="button"
            aria-label="Fit tree to view"
            title="Fit tree to view"
            onClick={fit}
            className="grid h-8 w-8 place-items-center rounded-lg border border-line bg-surface text-ink/70 hover:text-ink"
          >
            <Maximize2 className="h-4 w-4" />
          </button>
        </div>
      </div>

      <div
        ref={containerRef}
        className="relative h-[62vh] min-h-[420px] w-full cursor-grab touch-none overflow-hidden bg-surface active:cursor-grabbing"
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={endDrag}
        onPointerCancel={endDrag}
        onClick={(event) => {
          if (!(event.target as Element).closest("[data-node]")) onSelect(null);
        }}
      >
        {!hasItems ? (
          <div className="grid h-full place-items-center p-6 text-center">
            <div>
              <Users className="mx-auto h-8 w-8 text-brand" />
              <p className="mt-3 font-display text-lg font-bold text-ink">Your vault tree is empty</p>
              <p className="mt-1 max-w-sm text-sm text-muted">
                Add a family member or a document to start growing the tree. Documents assigned to you, a family member, or left
                unassigned all appear here.
              </p>
            </div>
          </div>
        ) : (
          <svg width={size.width || "100%"} height={size.height || "100%"} className="block">
            <g transform={`translate(${transform.x},${transform.y}) scale(${transform.k})`}>
              {layout.links.map((edge) => {
                const sourceWidth = shapeFor(edge.source.data).w;
                const path =
                  link({ source: { x: edge.source.y + sourceWidth, y: edge.source.x }, target: { x: edge.target.y, y: edge.target.x } }) ??
                  "";
                const active = selectedAncestors.has(edge.source.data.id) && selectedAncestors.has(edge.target.data.id);
                return (
                  <path
                    key={`${edge.source.data.id}-${edge.target.data.id}`}
                    d={path}
                    className={cn("fill-none", active ? "stroke-brand" : linkTone, edge.target.data.expiryState === "expired" && "stroke-red-400/70")}
                    strokeWidth={active ? 2 : 1.4}
                  />
                );
              })}

              {layout.nodes.map((node) => {
                const data = node.data;
                const { w, h } = shapeFor(data);
                const isCollapsed = collapsed.has(data.id);
                const childCount = data.children?.length ?? 0;
                const hasChildren = childCount > 0;
                const selected = selectedId === data.id;
                const inPath = selectedAncestors.has(data.id);
                const isMember = data.kind === "member" || data.kind === "root";
                const isLeaf = data.kind === "document" || data.kind === "event";
                return (
                  <g
                    key={data.id}
                    data-node={data.id}
                    transform={`translate(${node.y},${node.x})`}
                    role="button"
                    tabIndex={0}
                    aria-label={`${data.label}${data.sublabel ? `, ${data.sublabel}` : ""}`}
                    className="cursor-pointer outline-none"
                    onClick={(event) => {
                      event.stopPropagation();
                      activate(node);
                    }}
                    onKeyDown={(event) => {
                      if (event.key === "Enter" || event.key === " ") {
                        event.preventDefault();
                        event.stopPropagation();
                        activate(node);
                      }
                    }}
                    onDoubleClick={(event) => {
                      event.stopPropagation();
                      if (isMember && hasChildren) toggle(data.id);
                    }}
                  >
                    <title>{`${data.label}${data.sublabel ? ` — ${data.sublabel}` : ""}`}</title>
                    <rect
                      x={0}
                      y={-h / 2}
                      width={w}
                      height={h}
                      rx={isMember ? 18 : 12}
                      className={cn(
                        "stroke-line transition-[fill] duration-150",
                        data.kind === "root" && "fill-brand-soft stroke-brand/40",
                        data.kind === "member" && "fill-panel",
                        (data.kind === "branch" || data.kind === "group") && "fill-panel/70",
                        isLeaf && "fill-surface",
                        (selected || inPath) && "stroke-brand",
                        data.expiryState === "expired" && "stroke-red-400/70",
                        data.expiryState === "expiring" && "stroke-amber-400/80"
                      )}
                      strokeWidth={selected ? 2.4 : inPath ? 1.8 : 1.2}
                    />

                    {isMember ? (
                      <>
                        <circle cx={32} cy={0} r={19} className={data.kind === "root" ? "fill-brand" : "fill-brand-soft"} />
                        <text x={32} y={4.5} textAnchor="middle" className={cn("text-[11px] font-bold", data.kind === "root" ? "fill-white" : "fill-brand-strong")}>
                          {initials(data.label)}
                        </text>
                        <text x={62} y={-5} className="fill-ink text-[14px] font-bold">
                          {truncate(data.label, 20)}
                        </text>
                        <text x={62} y={13} className="fill-muted text-[10.5px]">
                          {truncate(data.sublabel ?? "", 32)}
                        </text>
                      </>
                    ) : data.kind === "branch" || data.kind === "group" ? (
                      <>
                        <text x={14} y={4} className="fill-ink text-[12px] font-semibold">
                          {truncate(data.label, 17)}
                        </text>
                        <text x={14} y={16} className="fill-muted text-[9.5px]">
                          {data.kind === "branch" ? (data.label === "Documents" ? "documents" : "events") : "type"}
                        </text>
                        <g transform={`translate(${w - 34},0)`}>
                          <circle r={11} className="fill-brand-soft" />
                          <text y={3.5} textAnchor="middle" className="fill-brand-strong text-[9px] font-bold">
                            {data.sublabel ?? childCount}
                          </text>
                        </g>
                      </>
                    ) : (
                      <>
                        <circle cx={18} cy={0} r={4.5} className={data.kind === "event" ? "fill-violet-500" : cn(dotTones[data.expiryState ?? "none"])} />
                        <text x={32} y={-4} className="fill-ink text-[13px] font-semibold">
                          {truncate(data.label, 26)}
                        </text>
                        <text x={32} y={13} className={cn("text-[10.5px]", data.kind === "event" ? "fill-muted" : statusText(data))}>
                          {truncate(data.sublabel ?? "", 34)}
                        </text>
                      </>
                    )}

                    {hasChildren && data.kind !== "root" ? (
                      <g
                        transform={`translate(${w + 12},0)`}
                        role="button"
                        aria-label={isCollapsed ? `Expand ${data.label}` : `Collapse ${data.label}`}
                        onClick={(event) => {
                          event.stopPropagation();
                          toggle(data.id);
                        }}
                        className="cursor-pointer"
                      >
                        <circle r={9} className="fill-surface stroke-line" strokeWidth={1.2} />
                        <text y={3.5} textAnchor="middle" className="fill-muted text-[10px] font-bold">
                          {isCollapsed ? "+" : "−"}
                        </text>
                      </g>
                    ) : null}
                  </g>
                );
              })}
            </g>
          </svg>
        )}
      </div>

      <p className="border-t border-line bg-panel/40 px-4 py-2.5 text-xs text-muted sm:px-5">
        Click a person to open their dossier, or a document/event to jump to it. Arrows expand branches; drag to pan, scroll to zoom,
        double-click a person to fold their branch.
      </p>
    </div>
  );
}
