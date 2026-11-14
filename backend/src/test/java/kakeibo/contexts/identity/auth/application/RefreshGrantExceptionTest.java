package kakeibo.contexts.identity.auth.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class RefreshGrantExceptionTest {

    @Test
    void exposesStableMachineCodesForTerminalGrantFailures() {
        Map<RefreshGrantException.Code, String> expected =
                Map.of(
                        RefreshGrantException.Code.INVALID_GRANT, "invalid_grant",
                        RefreshGrantException.Code.FAMILY_REVOKED, "family_revoked",
                        RefreshGrantException.Code.TOKEN_REUSE_DETECTED, "token_reuse_detected",
                        RefreshGrantException.Code.SESSION_IDLE_EXPIRED, "session_idle_expired",
                        RefreshGrantException.Code.SESSION_ABSOLUTE_EXPIRED, "session_absolute_expired",
                        RefreshGrantException.Code.IDEMPOTENCY_REPLAY_EXPIRED, "idempotency_replay_expired",
                        RefreshGrantException.Code.ROTATION_CONFLICT, "rotation_conflict");

        assertThat(RefreshGrantException.Code.values())
                .containsExactlyInAnyOrderElementsOf(expected.keySet());
        expected.forEach((code, wireCode) -> assertThat(code.wireCode()).isEqualTo(wireCode));
    }

    @Test
    void retainsTheTypedCodeWithoutUsingSensitiveDetailsAsItsMessage() {
        RefreshGrantException exception =
                new RefreshGrantException(
                        RefreshGrantException.Code.INVALID_GRANT, "Refresh grant is invalid");

        assertThat(exception.code()).isEqualTo(RefreshGrantException.Code.INVALID_GRANT);
        assertThat(exception).hasMessage("Refresh grant is invalid");
    }
}
