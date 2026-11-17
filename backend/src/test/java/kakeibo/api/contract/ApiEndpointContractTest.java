package kakeibo.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.TreeSet;
import kakeibo.api.controller.AccountController;
import kakeibo.api.controller.AccountProviderController;
import kakeibo.api.controller.AuthController;
import kakeibo.api.controller.BankImportRuleController;
import kakeibo.api.controller.BudgetController;
import kakeibo.api.controller.CategoryController;
import kakeibo.api.controller.HealthController;
import kakeibo.api.controller.MufgImportController;
import kakeibo.api.controller.RealtimeEventStreamController;
import kakeibo.api.controller.ReauthController;
import kakeibo.api.controller.ReceiptController;
import kakeibo.api.controller.ReceiptEventStreamController;
import kakeibo.api.controller.ReportingController;
import kakeibo.api.controller.TransactionController;
import kakeibo.api.controller.TransactionImportController;
import kakeibo.api.controller.UserController;
import kakeibo.api.controller.UserSessionController;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

class ApiEndpointContractTest {

    private static final Set<String> EXPECTED_ENDPOINTS =
            Set.of(
                    "GET /account-providers",
                    "GET /accounts",
                    "GET /accounts/deletion-operations/{operationId}",
                    "GET /accounts/{id}/deletion-preview",
                    "GET /auth/me",
                    "GET /banks/mufg/rule-templates",
                    "GET /banks/mufg/rules",
                    "GET /banks/mufg/setup",
                    "GET /budgets",
                    "GET /categories",
                    "GET /events",
                    "GET /health/db",
                    "GET /receipts",
                    "GET /receipts/capabilities",
                    "GET /receipts/events",
                    "GET /receipts/{receiptId}",
                    "GET /receipts/{receiptId}/draft",
                    "GET /receipts/{receiptId}/preview",
                    "GET /receipts/{receiptId}/preview/content",
                    "GET /reports/calendar-day",
                    "GET /reports/calendar-month",
                    "GET /reports/cashflow-range",
                    "GET /reports/monthly-summary",
                    "GET /reports/net-worth",
                    "GET /transactions",
                    "GET /transactions/{transactionId}",
                    "GET /transactions/import/pdf/history",
                    "GET /transactions/import/pdf/history/{id}",
                    "GET /users/me",
                    "GET /users/me/sessions",
                    "PATCH /accounts/{id}",
                    "PATCH /banks/mufg/rules/{ruleId}",
                    "PATCH /categories/{id}",
                    "PATCH /drafts/{draftId}",
                    "PATCH /receipts/{receiptId}/draft",
                    "PATCH /transactions/{transactionId}",
                    "PATCH /users/me",
                    "POST /accounts",
                    "POST /accounts/{id}/adjust-balance",
                    "POST /accounts/{id}/archive",
                    "POST /accounts/{id}/delete",
                    "POST /accounts/{id}/unarchive",
                    "POST /auth/forgot-password",
                    "POST /auth/google",
                    "POST /auth/login",
                    "POST /auth/logout",
                    "POST /auth/refresh",
                    "POST /auth/register",
                    "POST /auth/reset-password",
                    "POST /banks/mufg/imports/commit",
                    "POST /banks/mufg/imports/preview",
                    "POST /banks/mufg/imports/reset",
                    "POST /banks/mufg/rule-templates/{templateKey}/enable",
                    "POST /banks/mufg/rules",
                    "POST /banks/mufg/rules/{ruleId}/delete",
                    "POST /budgets",
                    "POST /categories",
                    "POST /categories/{id}/delete",
                    "POST /drafts/{draftId}/confirm",
                    "POST /receipts/upload-manifest",
                    "POST /receipts/uploads/register",
                    "POST /receipts/{receiptId}/assets/{intentId}/binary",
                    "POST /receipts/{receiptId}/assets/{intentId}/complete",
                    "POST /receipts/{receiptId}/binary",
                    "POST /receipts/{receiptId}/cancel",
                    "POST /receipts/{receiptId}/confirm",
                    "POST /receipts/{receiptId}/retry",
                    "POST /reauth/challenges/email",
                    "POST /reauth/challenges/email/verify",
                    "POST /reauth/verify-password",
                    "POST /transactions",
                    "POST /transactions/import/pdf/commit",
                    "POST /transactions/import/pdf/preview",
                    "POST /transactions/{transactionId}/delete",
                    "POST /transactions/{transactionId}/reset-from-source",
                    "POST /users/me/password",
                    "POST /users/me/sessions/revoke-all",
                    "POST /users/me/sessions/{deviceId}/revoke");

    @Test
    void endpoint_contract_must_match_snapshot() {
        Set<String> actual = new TreeSet<>();
        collectControllerEndpoints(actual, AccountController.class);
        collectControllerEndpoints(actual, AccountProviderController.class);
        collectControllerEndpoints(actual, AuthController.class);
        collectControllerEndpoints(actual, BankImportRuleController.class);
        collectControllerEndpoints(actual, BudgetController.class);
        collectControllerEndpoints(actual, CategoryController.class);
        collectControllerEndpoints(actual, HealthController.class);
        collectControllerEndpoints(actual, MufgImportController.class);
        collectControllerEndpoints(actual, RealtimeEventStreamController.class);
        collectControllerEndpoints(actual, ReauthController.class);
        collectControllerEndpoints(actual, ReceiptController.class);
        collectControllerEndpoints(actual, ReceiptEventStreamController.class);
        collectControllerEndpoints(actual, ReportingController.class);
        collectControllerEndpoints(actual, TransactionController.class);
        collectControllerEndpoints(actual, TransactionImportController.class);
        collectControllerEndpoints(actual, UserController.class);
        collectControllerEndpoints(actual, UserSessionController.class);

        assertThat(actual).isEqualTo(new TreeSet<>(EXPECTED_ENDPOINTS));
    }

    /**
     * Collects HTTP verb and normalized path pairs declared on a controller class and its handler methods.
     *
     * @param endpoints target set receiving formatted {@code METHOD /path} endpoint signatures
     * @param controllerClass controller class to inspect for Spring request-mapping annotations
     */
    private void collectControllerEndpoints(Set<String> endpoints, Class<?> controllerClass) {
        String[] classPaths = extractPaths(controllerClass.getAnnotation(RequestMapping.class));
        for (Method method : controllerClass.getDeclaredMethods()) {
            collectMethodMapping(
                    endpoints, classPaths, method, "GET", method.getAnnotation(GetMapping.class));
            collectMethodMapping(
                    endpoints, classPaths, method, "POST", method.getAnnotation(PostMapping.class));
            collectMethodMapping(
                    endpoints, classPaths, method, "PATCH", method.getAnnotation(PatchMapping.class));
            collectMethodMapping(
                    endpoints, classPaths, method, "PUT", method.getAnnotation(PutMapping.class));
            collectMethodMapping(
                    endpoints, classPaths, method, "DELETE", method.getAnnotation(DeleteMapping.class));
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
        String[] methodPaths = extractPaths(mappingAnnotation);
        for (String classPath : classPaths) {
            for (String methodPath : methodPaths) {
                endpoints.add(httpMethod + " " + normalizePath(classPath, methodPath));
            }
        }
    }

    /**
     * Extracts mapped route paths from a Spring request-mapping annotation, falling back to {@code value} when {@code path} is empty.
     *
     * @param annotation Spring mapping annotation instance to inspect via reflection
     * @return extracted route strings, or an empty array when neither attribute defines paths
     */
    private String[] extractPaths(Annotation annotation) {
        if (annotation == null) {
            return new String[] {""};
        }
        try {
            Method valueMethod = annotation.annotationType().getMethod("value");
            String[] values = (String[]) valueMethod.invoke(annotation);
            if (values.length > 0) {
                return values;
            }
            Method pathMethod = annotation.annotationType().getMethod("path");
            String[] paths = (String[]) pathMethod.invoke(annotation);
            return paths.length > 0 ? paths : new String[] {""};
        } catch (Exception ex) {
            return new String[] {""};
        }
    }

    private String normalizePath(String classPath, String methodPath) {
        String combined = (classPath == null ? "" : classPath) + (methodPath == null ? "" : methodPath);
        if (combined.isBlank()) {
            return "/";
        }
        if (!combined.startsWith("/")) {
            combined = "/" + combined;
        }
        return combined.replaceAll("//+", "/");
    }
}
