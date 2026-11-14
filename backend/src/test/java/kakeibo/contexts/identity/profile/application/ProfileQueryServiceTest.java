package kakeibo.contexts.identity.profile.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.profile.application.ProfileQueryService.MeQuery;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import org.junit.jupiter.api.Test;

class ProfileQueryServiceTest {

    @Test
    void meReturnsProfileFlagsAndTheExistingCurrencyFallback() {
        UUID userId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        IdentityUserRepository users = mock(IdentityUserRepository.class);
        when(users.findById(userId))
                .thenReturn(
                        Optional.of(
                                new IdentityUser(
                                        userId,
                                        "user@example.com",
                                        "User",
                                        "password-hash",
                                        "google-subject",
                                        "USER",
                                        " ",
                                        now.minusDays(1),
                                        now)));

        var result = new ProfileQueryService(users).me(new MeQuery(userId));

        assertThat(result.googleLinked()).isTrue();
        assertThat(result.hasPassword()).isTrue();
        assertThat(result.baseCurrency()).isEqualTo("VND");
    }
}
