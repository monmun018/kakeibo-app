package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import kakeibo.api.contract.accounts.AccountProviderCatalogDto;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

class AccountProviderControllerTest {

    private static final int MUFG_PROVIDER_CODE = 101;

    private final AccountProviderController controller = new AccountProviderController();

    @Test
    void returnsAllKnownProvidersWithAllowedTypesAndCurrencies() {
        ResponseEntity<List<AccountProviderCatalogDto>> response = controller.listProviders();
        List<AccountProviderCatalogDto> providers = response.getBody();

        assertThat(providers).isNotNull();
        assertThat(providers).isNotEmpty();

        AccountProviderCatalogDto mufg =
                providers.stream().filter(p -> p.code() == MUFG_PROVIDER_CODE).findFirst().orElseThrow();
        assertThat(mufg.key()).isEqualTo("mufg");
        assertThat(mufg.label()).isEqualTo("MUFG");
        assertThat(mufg.allowedTypes()).containsExactly("bank");
        assertThat(mufg.allowedCurrencies()).containsExactly("JPY");
    }
}
