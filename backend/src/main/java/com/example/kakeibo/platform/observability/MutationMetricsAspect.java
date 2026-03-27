package com.example.kakeibo.platform.observability;

import com.example.kakeibo.api.error.ConflictException;
import com.example.kakeibo.api.error.ImportConflictException;
import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.api.error.UnprocessableException;
import com.example.kakeibo.contexts.imports.EncryptedPdfException;
import com.example.kakeibo.contexts.imports.ParseFailureException;
import com.example.kakeibo.contexts.imports.UnsupportedFormatException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

@Aspect
@Component
public class MutationMetricsAspect {

    private static final String METRIC_MUTATION_TOTAL = "kakeibo_mutation_total";
    private static final String METRIC_MUTATION_DURATION = "kakeibo_mutation_duration_seconds";

    private final MeterRegistry meterRegistry;

    public MutationMetricsAspect(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Around("@annotation(mutationAction)")
    public Object around(ProceedingJoinPoint joinPoint, MutationAction mutationAction) throws Throwable {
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

    private String mapErrorCode(Throwable throwable) {
        if (throwable instanceof NotFoundException) {
            return "NOT_FOUND";
        }
        if (throwable instanceof ImportConflictException) {
            return "IMPORT_CONFLICT";
        }
        if (throwable instanceof ConflictException) {
            return "CONFLICT";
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
