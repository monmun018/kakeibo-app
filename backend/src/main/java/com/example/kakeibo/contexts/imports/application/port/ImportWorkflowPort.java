package com.example.kakeibo.contexts.imports.application.port;

import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.CommitImportCommand;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportCommitResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryDetailQuery;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryDetailResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryQuery;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportHistoryResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.ImportPreviewResult;
import com.example.kakeibo.contexts.imports.application.TransactionImportApplicationService.PreviewImportCommand;

public interface ImportWorkflowPort {

    ImportPreviewResult preview(PreviewImportCommand command);

    ImportCommitResult commit(CommitImportCommand command);

    ImportHistoryResult history(ImportHistoryQuery query);

    ImportHistoryDetailResult historyDetail(ImportHistoryDetailQuery query);
}
