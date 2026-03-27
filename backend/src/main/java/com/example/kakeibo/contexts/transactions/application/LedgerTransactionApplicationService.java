package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class LedgerTransactionApplicationService {

    private final RecordEntryCommandHandler recordEntryCommandHandler;
    private final RecordTransferCommandHandler recordTransferCommandHandler;
    private final UpdateEntryCommandHandler updateEntryCommandHandler;
    private final DeleteEntryCommandHandler deleteEntryCommandHandler;
    private final ListTransactionsQueryHandler listTransactionsQueryHandler;
    private final CalendarMonthQueryHandler calendarMonthQueryHandler;
    private final CalendarDayQueryHandler calendarDayQueryHandler;

    public LedgerTransactionApplicationService(
            RecordEntryCommandHandler recordEntryCommandHandler,
            RecordTransferCommandHandler recordTransferCommandHandler,
            UpdateEntryCommandHandler updateEntryCommandHandler,
            DeleteEntryCommandHandler deleteEntryCommandHandler,
            ListTransactionsQueryHandler listTransactionsQueryHandler,
            CalendarMonthQueryHandler calendarMonthQueryHandler,
            CalendarDayQueryHandler calendarDayQueryHandler) {
        this.recordEntryCommandHandler = recordEntryCommandHandler;
        this.recordTransferCommandHandler = recordTransferCommandHandler;
        this.updateEntryCommandHandler = updateEntryCommandHandler;
        this.deleteEntryCommandHandler = deleteEntryCommandHandler;
        this.listTransactionsQueryHandler = listTransactionsQueryHandler;
        this.calendarMonthQueryHandler = calendarMonthQueryHandler;
        this.calendarDayQueryHandler = calendarDayQueryHandler;
    }

    public LedgerCommandResult recordEntry(RecordEntryCommand command) {
        return recordEntryCommandHandler.handle(command);
    }

    public LedgerCommandResult recordTransfer(RecordTransferCommand command) {
        return recordTransferCommandHandler.handle(command);
    }

    public LedgerCommandResult updateEntry(UpdateEntryCommand command) {
        return updateEntryCommandHandler.handle(command);
    }

    public LedgerCommandResult deleteEntry(DeleteEntryCommand command) {
        return deleteEntryCommandHandler.handle(command);
    }

    public PageResult<TransactionReadItem> listTransactions(
            UUID userId,
            LocalDate from,
            LocalDate to,
            UUID accountId,
            UUID categoryId,
            ReadTransactionType type,
            int page,
            int size) {
        return listTransactionsQueryHandler.handle(userId, from, to, accountId, categoryId, type, page, size);
    }

    public CalendarMonthResult calendarMonth(
            UUID userId, YearMonth month, UUID accountId, UUID categoryId, ReadTransactionType type) {
        return calendarMonthQueryHandler.handle(userId, month, accountId, categoryId, type);
    }

    public CalendarDayResult calendarDay(
            UUID userId, LocalDate date, UUID accountId, UUID categoryId, ReadTransactionType type) {
        return calendarDayQueryHandler.handle(userId, date, accountId, categoryId, type);
    }
}
