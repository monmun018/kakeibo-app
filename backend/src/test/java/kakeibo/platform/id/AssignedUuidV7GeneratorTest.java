package kakeibo.platform.id;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import kakeibo.platform.persistence.AssignedUuidV7Generator;
import org.hibernate.generator.EventType;
import org.junit.jupiter.api.Test;

class AssignedUuidV7GeneratorTest {
  @Test
  void preservesAnArchivedIdentityInsteadOfBreakingRestoredReferences() {
    UUID archived = UUID.fromString("95404c93-56d2-4e65-946e-ce4a1441c7e4");
    var generator = new AssignedUuidV7Generator();
    assertThat(generator.allowAssignedIdentifiers()).isTrue();
    assertThat(generator.generate(null, null, archived, EventType.INSERT)).isEqualTo(archived);
    assertThat(((UUID) generator.generate(null, null, null, EventType.INSERT)).version())
        .isEqualTo(7);
  }
}
