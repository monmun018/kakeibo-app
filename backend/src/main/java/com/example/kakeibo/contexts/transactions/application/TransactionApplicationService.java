package com.example.kakeibo.contexts.transactions.application;

import com.example.kakeibo.contexts.transactions.domain.ReadTransactionType;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class TransactionApplicationService {

    private final CanonicalTransactionApplicationService canonicalTransactionApplicationService;
    private final ListTransactionsQueryHandler listTransactionsQueryHandler;
    private final CalendarMonthQueryHandler calendarMonthQueryHandler;
    private final CalendarDayQueryHandler calendarDayQueryHandler;

    public TransactionApplicationService(
            CanonicalTransactionApplicationService canonicalTransactionApplicationService,
            ListTransactionsQueryHandler listTransactionsQueryHandler,
            CalendarMonthQueryHandler calendarMonthQueryHandler,
            CalendarDayQueryHandler calendarDayQueryHandler) {
        this.canonicalTransactionApplicationService = canonicalTransactionApplicationService;
        this.listTransactionsQueryHandler = listTransactionsQueryHandler;
        this.calendarMonthQueryHandler = calendarMonthQueryHandler;
        this.calendarDayQueryHandler = calendarDayQueryHandler;
    }

    public TransactionCommandResult recordEntry(RecordEntryCommand command) {
        return canonicalTransactionApplicationService.recordEntry(command);
    }

    public TransactionCommandResult recordTransfer(RecordTransferCommand command) {
        return canonicalTransactionApplicationService.recordTransfer(command);
    }

    public TransactionCommandResult updateEntry(UpdateEntryCommand command) {
        return canonicalTransactionApplicationService.updateEntry(command);
    }

    public TransactionCommandResult deleteEntry(DeleteEntryCommand command) {
        canonicalTransactionApplicationService.deleteEntry(command);
        return new TransactionCommandResult(command.transactionId(), command.commandKey(), java.time.OffsetDateTime.now());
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
