import { describe, it, expect } from 'vitest';
import { render, screen } from '@testing-library/react';
import { ReceiptImageViewer } from '../features/receipts/components/ReceiptImageViewer';
import { ReceiptEvidenceItem } from '../features/receipts/model';

describe('ReceiptImageViewer', () => {
  it('renders image and overlays bounding box when activeField has matching evidence on active asset and page', () => {
    const evidence: ReceiptEvidenceItem[] = [
      {
        id: 'ev-1',
        fieldPath: 'totalAmount',
        pageId: 'page-1',
        assetId: 'asset-1',
        pageNumber: 1,
        receiptPageOrdinal: 1,
        boundingBox: { ymin: 400, xmin: 500, ymax: 450, xmax: 800 },
        extractedText: '¥1,280',
        confidenceScore: 0.98,
      },
    ];
    render(
      <ReceiptImageViewer
        imageUrl="/receipt-page1.jpg"
        evidence={evidence}
        activeField="totalAmount"
        currentAssetId="asset-1"
        currentPageNumber={1}
      />
    );
    const overlay = screen.getByTestId('evidence-box-totalAmount');
    expect(overlay).toBeInTheDocument();
    expect(overlay).toHaveStyle({ top: '40%', left: '50%' });
  });

  it('does not highlight evidence from a different asset even when local page numbers match', () => {
    // Both assets have pageNumber: 1, but evidence belongs to asset-2
    const evidence: ReceiptEvidenceItem[] = [
      {
        id: 'ev-2',
        fieldPath: 'totalAmount',
        pageId: 'page-2',
        assetId: 'asset-2',
        pageNumber: 1,
        receiptPageOrdinal: 2,
        boundingBox: { ymin: 400, xmin: 500, ymax: 450, xmax: 800 },
        extractedText: '¥5,000',
        confidenceScore: 0.95,
      },
    ];
    render(
      <ReceiptImageViewer
        imageUrl="/receipt-page1.jpg"
        evidence={evidence}
        activeField="totalAmount"
        currentAssetId="asset-1" // Viewing asset-1, which has no evidence for totalAmount
        currentPageNumber={1}
      />
    );
    // Should NOT show evidence box from asset-2 on asset-1's view
    expect(screen.queryByTestId('evidence-box-totalAmount')).not.toBeInTheDocument();
  });

  it('does not render fake bounding box when field has no evidence', () => {
    render(
      <ReceiptImageViewer
        imageUrl="/receipt-page1.jpg"
        evidence={[]}
        activeField="transactionDate"
        currentAssetId="asset-1"
        currentPageNumber={1}
      />
    );
    expect(screen.queryByTestId('evidence-box-transactionDate')).not.toBeInTheDocument();
  });

  it('correctly handles snake_case bounding_box and ignores malformed coordinates', () => {
    const mixedEvidence: any[] = [
      {
        id: 'ev-snake',
        fieldPath: 'merchantName',
        bounding_box: { ymin: 100, xmin: 200, ymax: 150, xmax: 600 },
        extractedText: 'FamilyMart',
      },
      {
        id: 'ev-invalid',
        fieldPath: 'currency',
        bounding_box: null,
      },
    ];
    render(
      <ReceiptImageViewer
        imageUrl="/receipt-page1.jpg"
        evidence={mixedEvidence}
        activeField="merchantName"
        currentPageNumber={1}
      />
    );
    const box = screen.getByTestId('evidence-box-merchantName');
    expect(box).toBeInTheDocument();
    expect(box).toHaveStyle({ top: '10%', left: '20%' });
  });

  it('does not render out-of-range or inverted source boxes', () => {
    render(
      <ReceiptImageViewer
        imageUrl="/receipt-page1.jpg"
        evidence={[
          {
            id: 'ev-out-of-range',
            fieldPath: 'totalAmount',
            boundingBox: { ymin: 900, xmin: 800, ymax: 1100, xmax: 700 },
            extractedText: 'invalid',
            confidenceScore: null,
          },
        ]}
        activeField="totalAmount"
        currentPageNumber={1}
      />,
    );
    expect(screen.queryByTestId('evidence-box-totalAmount')).not.toBeInTheDocument();
  });
});
