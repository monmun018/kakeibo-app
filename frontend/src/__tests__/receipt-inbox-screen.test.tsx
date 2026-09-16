import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { ReceiptInboxScreen } from '../features/receipts/ReceiptInboxScreen';

const mockReceipts = [
  {
    id: 'rcpt-1',
    status: 'REVIEW_READY' as const,
    version: 1,
    merchantName: 'Aeon Mall',
    totalAmount: '4500.00',
    currency: 'JPY',
    transactionDate: '2026-09-06',
    thumbnailUrl: '/thumb1.jpg',
    itemCount: 3,
    createdAt: '2026-09-06T10:00:00Z',
    updatedAt: '2026-09-06T10:00:00Z',
  },
];

describe('ReceiptInboxScreen', () => {
  it('renders default filter Cần kiểm tra and receipt card CTA', () => {
    render(<ReceiptInboxScreen initialReceipts={mockReceipts} onOpenReceipt={vi.fn()} />);
    expect(screen.getByText('Cần kiểm tra')).toBeInTheDocument();
    expect(screen.getByText('Aeon Mall')).toBeInTheDocument();
    expect(screen.getByText('Kiểm tra ngay')).toBeInTheDocument();
  });

  it('switches tabs without reloading entire page', async () => {
    render(<ReceiptInboxScreen initialReceipts={mockReceipts} onOpenReceipt={vi.fn()} />);
    const processingTab = screen.getByRole('button', { name: 'Đang xử lý' });
    fireEvent.click(processingTab);
    expect(processingTab).toHaveClass('font-semibold');
  });
});
