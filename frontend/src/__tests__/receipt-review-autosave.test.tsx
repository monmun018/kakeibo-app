import { describe, it, expect, vi } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { useReceiptAutosave } from '../features/receipts/hooks/useReceiptAutosave';

describe('useReceiptAutosave', () => {
  it('debounces patch calls by 800ms and maintains single in-flight mutation', async () => {
    vi.useFakeTimers();
    const mockSave = vi.fn().mockResolvedValue({ version: 2 });
    const { result } = renderHook(() =>
      useReceiptAutosave({ receiptId: 'rcpt-1', initialVersion: 1, onSave: mockSave })
    );

    act(() => {
      result.current.scheduleSave({ merchantName: '7-11' });
    });
    expect(result.current.status).toBe('DIRTY');
    expect(mockSave).not.toHaveBeenCalled();

    act(() => {
      vi.advanceTimersByTime(800);
    });
    expect(mockSave).toHaveBeenCalledTimes(1);
    expect(result.current.status).toBe('SAVING');

    await act(async () => {
      await Promise.resolve();
    });
    expect(result.current.status).toBe('SAVED');
    vi.useRealTimers();
  });

  it('immediately flushes pending changes when flush() is invoked', async () => {
    vi.useFakeTimers();
    const mockSave = vi.fn().mockResolvedValue({ version: 2 });
    const { result } = renderHook(() =>
      useReceiptAutosave({ receiptId: 'rcpt-1', initialVersion: 1, onSave: mockSave })
    );

    act(() => {
      result.current.scheduleSave({ totalAmount: '1200' });
    });
    expect(result.current.status).toBe('DIRTY');

    let flushPromise: Promise<{ version: number }>;
    act(() => {
      flushPromise = result.current.flush();
    });

    await act(async () => {
      const res = await flushPromise;
      expect(res.version).toBe(2);
    });

    expect(mockSave).toHaveBeenCalledTimes(1);
    expect(result.current.status).toBe('SAVED');
    vi.useRealTimers();
  });
});
