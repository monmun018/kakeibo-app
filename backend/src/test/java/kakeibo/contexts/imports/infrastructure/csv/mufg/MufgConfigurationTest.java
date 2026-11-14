package kakeibo.contexts.imports.infrastructure.csv.mufg;

import static org.assertj.core.api.Assertions.assertThat;

import kakeibo.contexts.imports.domain.mufg.MufgSourceNormalizer;
import org.junit.jupiter.api.Test;

class MufgConfigurationTest {

    @Test
    void exposesMufgSourceNormalizerBean() {
        MufgConfiguration configuration = new MufgConfiguration();
        MufgSourceNormalizer normalizer = configuration.mufgSourceNormalizer();

        assertThat(normalizer).isNotNull();
    }
}
