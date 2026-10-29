"use client";

import React, { useState, useRef, useCallback, useSyncExternalStore } from "react";
import type { ReceiptEvidenceItem } from "../model";
import { ReceiptEvidenceOverlay } from "./ReceiptEvidenceOverlay";

export interface ReceiptImageViewerProps {
  imageUrl: string;
  evidence: ReceiptEvidenceItem[];
  activeField?: string | null;
  currentAssetId?: string;
  currentPageNumber?: number;
  currentPageId?: string;
  totalPages?: number;
  onPageChange?: (pageNumber: number) => void;
  className?: string;
}

export function ReceiptImageViewer({
  imageUrl,
  evidence,
  activeField,
  currentAssetId,
  currentPageNumber = 1,
  currentPageId,
  totalPages = 1,
  onPageChange,
  className = "",
}: ReceiptImageViewerProps) {
  const [scale, setScale] = useState(1);
  const [position, setPosition] = useState({ x: 0, y: 0 });
  const [isDragging, setIsDragging] = useState(false);
  const [dragStart, setDragStart] = useState({ x: 0, y: 0 });
  const [isFullscreen, setIsFullscreen] = useState(false);

  const containerRef = useRef<HTMLDivElement>(null);

  const handleZoomIn = () => setScale((s) => Math.min(s + 0.25, 3));
  const handleZoomOut = () => setScale((s) => Math.max(s - 0.25, 0.75));
  const handleReset = () => {
    setScale(1);
    setPosition({ x: 0, y: 0 });
  };

  const handleExitFullscreen = () => {
    setIsFullscreen(false);
    if (activeField) {
      setTimeout(() => {
        const el = document.getElementById(`field-${activeField}`);
        el?.focus();
      }, 50);
    }
  };

  const subscribeEscapeKey = useCallback(
    (onStoreChange: () => void) => {
      void onStoreChange;
      const handleKeyDown = (e: KeyboardEvent) => {
        if (e.key === "Escape" && isFullscreen) {
          handleExitFullscreen();
        }
      };
      window.addEventListener("keydown", handleKeyDown);
      return () => window.removeEventListener("keydown", handleKeyDown);
    },
    [isFullscreen, activeField],
  );
  useSyncExternalStore(subscribeEscapeKey, () => null, () => null);

  const handleMouseDown = (e: React.MouseEvent) => {
    if (scale <= 1) return;
    setIsDragging(true);
    setDragStart({ x: e.clientX - position.x, y: e.clientY - position.y });
  };

  const handleMouseMove = (e: React.MouseEvent) => {
    if (!isDragging) return;
    setPosition({
      x: e.clientX - dragStart.x,
      y: e.clientY - dragStart.y,
    });
  };

  const handleMouseUp = () => setIsDragging(false);

  return (
    <div
      className={`relative flex flex-col h-full bg-[var(--color-surface-subtle)] overflow-hidden select-none ${
        isFullscreen
          ? "fixed inset-0 z-50 rounded-none bg-slate-900/95"
          : `rounded-xl border border-[var(--color-border-subtle)] ${className}`
      }`}
    >
      {/* Top toolbar */}
      <div className="flex items-center justify-between px-4 py-2 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface)] z-10">
        <div className="flex items-center gap-2">
          {totalPages > 1 && (
            <div className="flex items-center gap-1.5 text-xs text-[var(--color-text-secondary)]">
              <button
                type="button"
                onClick={() => onPageChange?.(Math.max(currentPageNumber - 1, 1))}
                disabled={currentPageNumber <= 1}
                className="p-1 rounded hover:bg-[var(--color-surface-hover)] disabled:opacity-30 min-w-[44px] min-h-[44px]"
                aria-label="Trang trước"
              >
                ◀
              </button>
              <span>
                Trang {currentPageNumber}/{totalPages}
              </span>
              <button
                type="button"
                onClick={() => onPageChange?.(Math.min(currentPageNumber + 1, totalPages))}
                disabled={currentPageNumber >= totalPages}
                className="p-1 rounded hover:bg-[var(--color-surface-hover)] disabled:opacity-30 min-w-[32px] min-h-[32px]"
                aria-label="Trang sau"
              >
                ▶
              </button>
            </div>
          )}
        </div>

        <div className="flex items-center gap-1">
          <button
            type="button"
            onClick={handleZoomOut}
            className="p-1.5 rounded-lg text-xs hover:bg-[var(--color-surface-hover)] text-[var(--color-text-primary)] border border-[var(--color-border-subtle)] min-w-[44px] min-h-[44px] flex items-center justify-center"
            title="Thu nhỏ"
          >
            -
          </button>
          <span className="text-xs font-mono text-[var(--color-text-muted)] w-12 text-center">
            {Math.round(scale * 100)}%
          </span>
          <button
            type="button"
            onClick={handleZoomIn}
            className="p-1.5 rounded-lg text-xs hover:bg-[var(--color-surface-hover)] text-[var(--color-text-primary)] border border-[var(--color-border-subtle)] min-w-[44px] min-h-[44px] flex items-center justify-center"
            title="Phóng to"
          >
            +
          </button>
          <button
            type="button"
            onClick={handleReset}
            className="p-1.5 ml-1 rounded-lg text-xs hover:bg-[var(--color-surface-hover)] text-[var(--color-text-secondary)] border border-[var(--color-border-subtle)] min-w-[44px] min-h-[36px] flex items-center justify-center"
            title="Đặt lại kích thước"
          >
            Reset
          </button>
          <button
            type="button"
            onClick={() => {
              if (isFullscreen) {
                handleExitFullscreen();
              } else {
                setIsFullscreen(true);
              }
            }}
            className="p-1.5 ml-1 rounded-lg text-xs hover:bg-[var(--color-surface-hover)] text-[var(--color-text-secondary)] border border-[var(--color-border-subtle)] min-w-[44px] min-h-[36px] flex items-center justify-center gap-1 font-medium"
            title={isFullscreen ? "Thoát toàn màn hình (Esc)" : "Xem toàn màn hình"}
          >
            {isFullscreen ? "✕ Đóng" : "⛶ Toàn màn hình"}
          </button>
        </div>
      </div>

      {/* Viewport */}
      <div
        ref={containerRef}
        className="relative flex-1 overflow-hidden flex items-center justify-center p-4 cursor-grab active:cursor-grabbing"
        onMouseDown={handleMouseDown}
        onMouseMove={handleMouseMove}
        onMouseUp={handleMouseUp}
        onMouseLeave={handleMouseUp}
      >
        <div
          className="relative inline-block transition-transform duration-75 ease-out max-w-full max-h-full"
          style={{
            transform: `translate(${position.x}px, ${position.y}px) scale(${scale})`,
            transformOrigin: "center center",
          }}
        >
          {/* eslint-disable-next-line @next/next/no-img-element */}
          <img
            src={imageUrl}
            alt={`Trang ${currentPageNumber}`}
            className={`max-w-full object-contain rounded shadow-sm block ${
              isFullscreen ? "max-h-[85vh]" : "max-h-[70vh]"
            }`}
            draggable={false}
          />
          <ReceiptEvidenceOverlay
            evidence={evidence}
            activeField={activeField}
            currentAssetId={currentAssetId}
            currentPageNumber={currentPageNumber}
            currentPageId={currentPageId}
          />
        </div>
      </div>
    </div>
  );
}
