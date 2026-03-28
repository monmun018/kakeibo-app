package com.example.kakeibo.contexts.receipt.application.port;

import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.AcceptedResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ConfirmDraftCommand;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.CreateReceiptCommand;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.FeedbackCommand;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.GetDraftQuery;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.GetReceiptQuery;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ProcessReceiptCommand;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptConfirmResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptCreatedResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptDraftResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptFileUploadResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptProcessQueuedResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.ReceiptStatusResult;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.UpdateDraftCommand;
import com.example.kakeibo.contexts.receipt.application.LegacyReceiptOcrApplicationService.UploadFileCommand;
import java.time.OffsetDateTime;

public interface ReceiptWorkflowPort {

    ReceiptCreatedResult createReceipt(CreateReceiptCommand command);

    ReceiptFileUploadResult uploadFile(UploadFileCommand command);

    ReceiptProcessQueuedResult processReceipt(ProcessReceiptCommand command);

    ReceiptStatusResult getReceipt(GetReceiptQuery query);

    ReceiptDraftResult getDraft(GetDraftQuery query);

    ReceiptDraftResult updateDraft(UpdateDraftCommand command);

    ReceiptConfirmResult confirmDraft(ConfirmDraftCommand command);

    AcceptedResult feedback(FeedbackCommand command);

    int cleanupRawPayloads(OffsetDateTime cutoff);

    int failTimedOutJobs(OffsetDateTime cutoff);
}
