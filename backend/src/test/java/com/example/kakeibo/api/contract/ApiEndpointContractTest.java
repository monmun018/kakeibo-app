package com.example.kakeibo.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.kakeibo.api.controller.AccountController;
import com.example.kakeibo.api.controller.AuthController;
import com.example.kakeibo.api.controller.BudgetController;
import com.example.kakeibo.api.controller.CategoryController;
import com.example.kakeibo.api.controller.HealthController;
import com.example.kakeibo.api.controller.ReceiptOcrController;
import com.example.kakeibo.api.controller.ReportingController;
import com.example.kakeibo.api.controller.TransactionController;
import com.example.kakeibo.api.controller.TransactionImportController;
import com.example.kakeibo.api.controller.UserController;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

class ApiEndpointContractTest {

    private static final Set<String> EXPECTED_ENDPOINTS = Set.of(
            "GET /auth/me",
            "GET /categories",
            "GET /health/db",
            "GET /reports/calendar-day",
            "GET /reports/calendar-month",
            "GET /reports/cashflow-range",
            "GET /reports/monthly-summary",
            "GET /reports/net-worth",
            "GET /receipts",
            "GET /receipts/{receiptId}",
            "GET /receipts/{receiptId}/draft",
            "GET /receipts/{receiptId}/preview",
            "GET /receipts/{receiptId}/preview/content",
            "GET /transactions",
            "GET /transactions/import/pdf/history",
            "GET /transactions/import/pdf/history/{id}",
            "GET /users/me",
            "GET /accounts",
            "GET /budgets",
            "PATCH /categories/{id}",
            "PATCH /drafts/{draftId}",
            "PATCH /accounts/{id}",
            "PATCH /transactions/{transactionId}",
            "PATCH /users/me",
            "POST /accounts",
            "POST /accounts/{id}/adjust-balance",
            "POST /accounts/{id}/delete",
            "POST /auth/forgot-password",
            "POST /auth/google",
            "POST /auth/login",
            "POST /auth/logout",
            "POST /auth/refresh",
            "POST /auth/register",
            "POST /auth/reset-password",
            "POST /budgets",
            "POST /categories",
            "POST /categories/{id}/delete",
            "POST /drafts/{draftId}/confirm",
            "POST /receipts/uploads/register",
            "POST /receipts/{receiptId}/binary",
            "POST /receipts/{receiptId}/retry",
            "POST /transactions",
            "POST /transactions/import/pdf/commit",
            "POST /transactions/import/pdf/preview",
            "POST /transactions/{transactionId}/delete",
            "POST /users/me/password");

    @Test
    void endpoint_contract_must_match_snapshot() {
        Set<String> actual = new TreeSet<>();
        collectControllerEndpoints(actual, AccountController.class);
        collectControllerEndpoints(actual, AuthController.class);
        collectControllerEndpoints(actual, BudgetController.class);
        collectControllerEndpoints(actual, CategoryController.class);
        collectControllerEndpoints(actual, HealthController.class);
        collectControllerEndpoints(actual, ReceiptOcrController.class);
        collectControllerEndpoints(actual, ReportingController.class);
        collectControllerEndpoints(actual, TransactionController.class);
        collectControllerEndpoints(actual, TransactionImportController.class);
        collectControllerEndpoints(actual, UserController.class);

        assertThat(actual).isEqualTo(new TreeSet<>(EXPECTED_ENDPOINTS));
    }

    private void collectControllerEndpoints(Set<String> endpoints, Class<?> controllerClass) {
        String[] classPaths = extractPaths(controllerClass.getAnnotation(RequestMapping.class));
        for (Method method : controllerClass.getDeclaredMethods()) {
            collectMethodMapping(endpoints, classPaths, method, "GET", method.getAnnotation(GetMapping.class));
            collectMethodMapping(endpoints, classPaths, method, "POST", method.getAnnotation(PostMapping.class));
            collectMethodMapping(endpoints, classPaths, method, "PATCH", method.getAnnotation(PatchMapping.class));
        }
    }

    private void collectMethodMapping(
            Set<String> endpoints,
            String[] classPaths,
            Method method,
            String httpMethod,
            Annotation mappingAnnotation) {
        if (mappingAnnotation == null) {
            return;
        }
        String[] methodPaths;
        if (mappingAnnotation instanceof GetMapping getMapping) {
            methodPaths = getMapping.value();
        } else if (mappingAnnotation instanceof PostMapping postMapping) {
            methodPaths = postMapping.value();
        } else if (mappingAnnotation instanceof PatchMapping patchMapping) {
            methodPaths = patchMapping.value();
        } else {
            return;
        }
        if (methodPaths.length == 0) {
            methodPaths = new String[] {""};
        }
        for (String classPath : classPaths) {
            for (String methodPath : methodPaths) {
                endpoints.add(httpMethod + " " + normalizePath(classPath, methodPath));
            }
        }
    }

    private String[] extractPaths(RequestMapping requestMapping) {
        if (requestMapping == null) {
            return new String[] {""};
        }
        String[] values = requestMapping.value();
        return values.length == 0 ? new String[] {""} : values;
    }

    private String normalizePath(String classPath, String methodPath) {
        String base = classPath == null ? "" : classPath.strip();
        String sub = methodPath == null ? "" : methodPath.strip();
        if (!base.startsWith("/") && !base.isEmpty()) {
            base = "/" + base;
        }
        if (!sub.isEmpty() && !sub.startsWith("/")) {
            sub = "/" + sub;
        }
        String joined = (base + sub).replaceAll("//+", "/");
        return joined.isEmpty() ? "/" : joined;
    }
}
