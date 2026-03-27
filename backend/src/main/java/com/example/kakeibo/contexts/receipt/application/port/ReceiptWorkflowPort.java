package com.example.kakeibo.contexts.receipt.application.port;

import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.AcceptedResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ConfirmDraftCommand;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.CreateReceiptCommand;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.FeedbackCommand;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.GetDraftQuery;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.GetReceiptQuery;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ProcessReceiptCommand;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptConfirmResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptCreatedResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptDraftResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptFileUploadResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptProcessQueuedResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptStatusResult;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.UpdateDraftCommand;
import com.example.kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.UploadFileCommand;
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
