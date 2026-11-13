package kakeibo.platform.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import kakeibo.contexts.imports.mail.application.MailImportAccountCurrencyMismatchException;
import kakeibo.contexts.imports.mail.application.MailImportInvalidCandidateReviewException;
import kakeibo.contexts.imports.statement.application.ImportConflictException;
import kakeibo.contexts.imports.statement.domain.EncryptedPdfException;
import kakeibo.contexts.imports.statement.domain.ParseFailureException;
import kakeibo.contexts.imports.statement.domain.UnsupportedFormatException;
import kakeibo.contexts.ledger.account.application.AccountHasTransactionsException;
import kakeibo.contexts.ledger.account.domain.AccountCurrencyCannotChangeException;
import kakeibo.contexts.ledger.category.application.CategoryHasTransactionsException;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.application.UnprocessableException;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/** Aspect recording Micrometer counters and timers for methods annotated with {@link MutationAction}. */
@Aspect
@Component
public class MutationMetricsAspect {

    private static final String METRIC_MUTATION_TOTAL = "kakeibo_mutation_total";
    private static final String METRIC_MUTATION_DURATION = "kakeibo_mutation_duration_seconds";

    private final MeterRegistry meterRegistry;

    /** Creates the aspect and binds mutation counters and duration timers to {@code meterRegistry}. */
    public MutationMetricsAspect(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    /**
     * Intercepts {@link MutationAction}-annotated methods, propagates the target outcome or
     * exception, and records mutation count and duration metrics on every completion path.
     */
    @Around("@annotation(mutationAction)")
    public Object around(ProceedingJoinPoint joinPoint, MutationAction mutationAction)
            throws Throwable {
        String action = mutationAction.value();
        String result = "success";
        String errorCode = "NONE";
        long startedAt = System.nanoTime();
        try {
            return joinPoint.proceed();
        } catch (Throwable ex) {
            result = "error";
            errorCode = mapErrorCode(ex);
            throw ex;
        } finally {
            Counter.builder(METRIC_MUTATION_TOTAL)
                    .tag("action", action)
                    .tag("result", result)
                    .tag("error_code", errorCode)
                    .register(meterRegistry)
                    .increment();
            Timer.builder(METRIC_MUTATION_DURATION)
                    .tag("action", action)
                    .tag("result", result)
                    .register(meterRegistry)
                    .record(Duration.ofNanos(System.nanoTime() - startedAt));
        }
    }

    /**
     * Maps domain, validation, and persistence exceptions to stable {@code error_code} metric tag
     * values, falling back to {@code INTERNAL_ERROR} for unrecognized failures.
     */
    private String mapErrorCode(Throwable throwable) {
        if (throwable instanceof NotFoundException) {
            return "NOT_FOUND";
        }
        if (throwable instanceof ImportConflictException) {
            return "IMPORT_CONFLICT";
        }
        if (throwable instanceof AccountHasTransactionsException) {
            return "ACCOUNT_HAS_TRANSACTIONS";
        }
        if (throwable instanceof CategoryHasTransactionsException) {
            return "CATEGORY_HAS_TRANSACTIONS";
        }
        if (throwable instanceof AccountCurrencyCannotChangeException) {
            return "ACCOUNT_CURRENCY_CANNOT_CHANGE";
        }
        if (throwable instanceof MailImportAccountCurrencyMismatchException) {
            return "MAIL_IMPORT_ACCOUNT_CURRENCY_MISMATCH";
        }
        if (throwable instanceof MailImportInvalidCandidateReviewException) {
            return "MAIL_IMPORT_INVALID_CANDIDATE_REVIEW";
        }
        if (throwable instanceof ConflictException) {
            return "CONFLICT";
        }
        if (throwable instanceof DataIntegrityViolationException) {
            return "DATA_CONFLICT";
        }
        if (throwable instanceof IllegalArgumentException) {
            return "BAD_REQUEST";
        }
        if (throwable instanceof UnprocessableException
                || throwable instanceof UnsupportedFormatException
                || throwable instanceof EncryptedPdfException) {
            return "UNPROCESSABLE";
        }
        if (throwable instanceof ParseFailureException) {
            return "INTERNAL_ERROR";
        }
        return "INTERNAL_ERROR";
    }
}
