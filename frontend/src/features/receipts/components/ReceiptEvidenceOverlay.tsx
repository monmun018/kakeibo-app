"use client";

import React from "react";
import type { ReceiptEvidenceItem } from "../model";

export interface ReceiptEvidenceOverlayProps {
  evidence: ReceiptEvidenceItem[];
  activeField?: string | null;
  previewEvidence?: ReceiptEvidenceItem | null;
  currentAssetId?: string;
  currentPageNumber?: number;
  currentPageId?: string;
  onSelectEvidence?: (item: ReceiptEvidenceItem) => void;
}

function getValidBox(
  item: ReceiptEvidenceItem,
  currentAssetId?: string,
  currentPageNumber = 1,
  currentPageId?: string,
) {
  const box =
    item.boundingBox ||
    (item as unknown as { bounding_box?: ReceiptEvidenceItem["boundingBox"] }).bounding_box;
  if (!box) return null;
  if (
    typeof box.ymin !== "number" ||
    typeof box.xmin !== "number" ||
    typeof box.ymax !== "number" ||
    typeof box.xmax !== "number"
  ) {
    return null;
  }
  if (
    box.ymin < 0 ||
    box.xmin < 0 ||
    box.ymax > 1000 ||
    box.xmax > 1000 ||
    box.ymax <= box.ymin ||
    box.xmax <= box.xmin
  ) {
    return null;
  }
  if (currentPageId && item.pageId && item.pageId !== currentPageId) return null;
  if (currentAssetId && item.assetId && item.assetId !== currentAssetId) return null;
  if (
    currentPageNumber !== undefined &&
    item.pageNumber !== undefined &&
    item.pageNumber !== currentPageNumber
  ) {
    return null;
  }
  return box;
}

export function ReceiptEvidenceOverlay({
  evidence,
  activeField,
  previewEvidence,
  currentAssetId,
  currentPageNumber = 1,
  currentPageId,
  onSelectEvidence,
}: ReceiptEvidenceOverlayProps) {
  const previewBox = previewEvidence
    ? getValidBox(previewEvidence, currentAssetId, currentPageNumber, currentPageId)
    : null;

  if (previewEvidence && previewBox) {
    const top = `${previewBox.ymin / 10}%`;
    const left = `${previewBox.xmin / 10}%`;
    const height = `${(previewBox.ymax - previewBox.ymin) / 10}%`;
    const width = `${(previewBox.xmax - previewBox.xmin) / 10}%`;

    return (
      <div className="pointer-events-none absolute inset-0 overflow-hidden" aria-hidden="true">
        <div
          key={`preview-${previewEvidence.id}`}
          data-testid={`evidence-preview-${previewEvidence.fieldPath}`}
          style={{ top, left, height, width }}
          className="absolute rounded border-2 border-dashed border-[var(--color-primary-800)] bg-[var(--color-primary)]/10 shadow-sm transition-all duration-150"
        >
          {previewEvidence.extractedText && (
            <span className="absolute -top-5 left-0 max-w-xs truncate rounded bg-[var(--color-primary-800)] px-1.5 py-0.5 text-[10px] font-semibold text-[var(--color-text-inverse)] shadow">
              {previewEvidence.extractedText}
            </span>
          )}
        </div>
      </div>
    );
  }

  const activeItem = activeField
    ? evidence.find(
        (item) =>
          item.fieldPath === activeField &&
          getValidBox(item, currentAssetId, currentPageNumber, currentPageId) !== null,
      )
    : undefined;
  const activeBox = activeItem
    ? getValidBox(activeItem, currentAssetId, currentPageNumber, currentPageId)
    : null;

  return (
    <div className="pointer-events-none absolute inset-0 overflow-hidden" aria-hidden="true">
      {activeItem && activeBox && (
        <div
          key={activeItem.id}
          data-testid={`evidence-box-${activeItem.fieldPath}`}
          style={{
            top: `${activeBox.ymin / 10}%`,
            left: `${activeBox.xmin / 10}%`,
            height: `${(activeBox.ymax - activeBox.ymin) / 10}%`,
            width: `${(activeBox.xmax - activeBox.xmin) / 10}%`,
          }}
          className="pointer-events-auto absolute cursor-pointer rounded border-2 border-[var(--color-primary)] bg-[var(--color-primary)]/15 shadow-sm transition-all duration-150"
          onClick={() => onSelectEvidence?.(activeItem)}
          title={
            activeItem.extractedText
              ? `${activeItem.fieldPath}: ${activeItem.extractedText}`
              : activeItem.fieldPath
          }
        >
          {activeItem.extractedText && (
            <span className="absolute -top-5 left-0 max-w-xs truncate rounded bg-[var(--color-primary)] px-1.5 py-0.5 text-[10px] font-semibold text-[var(--color-primary-contrast)] shadow">
              {activeItem.extractedText}
            </span>
          )}
        </div>
      )}
    </div>
  );
}
