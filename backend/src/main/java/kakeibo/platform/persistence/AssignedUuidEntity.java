package kakeibo.platform.persistence;

import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * Distinguishes a new assigned-identity snapshot from a detached existing entity during restore.
 */
@MappedSuperclass
public abstract class AssignedUuidEntity implements Persistable<UUID> {
  @Transient private boolean persisted;

  /** Existing loaded entities use merge; freshly reconstructed snapshots use persist. */
  @Override
  public boolean isNew() {
    return !persisted;
  }

  /** Tracks lifecycle state without persisting a second version or changing the assigned UUID. */
  @PostLoad
  @PostPersist
  protected void markPersisted() {
    persisted = true;
  }
}
