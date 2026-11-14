package kakeibo.contexts.receipt.application;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Allocates strictly monotonic sequence numbers for each user's receipt event stream. */
@Service
public class ReceiptUserEventCursorService {

    private final ReceiptEventRepository eventRepo;

    public ReceiptUserEventCursorService(ReceiptEventRepository eventRepo) {
        this.eventRepo = eventRepo;
    }

    /**
     * Atomically increments and returns the next monotonic sequence number for a user.
     *
     * @param ownerId user ID owning the receipt event stream
     * @return strictly monotonic sequence number (1, 2, 3...)
     */
    @Transactional
    public long allocateNextSequence(UUID ownerId) {
        return eventRepo.allocateNextSequence(ownerId);
    }

    /**
     * Helper overload accepting String owner ID representation.
     *
     * @param ownerId String representation of user ID
     * @return strictly monotonic sequence number (1, 2, 3...)
     */
    @Transactional
    public long allocateNextSequence(String ownerId) {
        UUID uuid;
        try {
            uuid = UUID.fromString(ownerId);
        } catch (IllegalArgumentException e) {
            uuid = UUID.nameUUIDFromBytes(ownerId.getBytes(StandardCharsets.UTF_8));
        }
        return allocateNextSequence(uuid);
    }
}
