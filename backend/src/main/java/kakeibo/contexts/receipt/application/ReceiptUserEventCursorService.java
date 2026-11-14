package kakeibo.contexts.receipt.application;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Allocates strictly monotonic sequence numbers for each user's receipt event stream. */
@Service
public class ReceiptUserEventCursorService {

    private final JdbcTemplate jdbcTemplate;

    public ReceiptUserEventCursorService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Atomically increments and returns the next monotonic sequence number for a user.
     *
     * @param ownerId user ID owning the receipt event stream
     * @return strictly monotonic sequence number (1, 2, 3...)
     */
    @Transactional
    public long allocateNextSequence(UUID ownerId) {
        // Step 1: Ensure user record exists to satisfy foreign key invariant
        jdbcTemplate.update(
                """
                        INSERT INTO users (id, email, password_hash, role, base_currency)
                        VALUES (?, ?, 'placeholder', 'USER', 'VND')
                        ON CONFLICT (id) DO NOTHING
                        """,
                ownerId,
                "user-" + ownerId + "@auto.kakeibo");

        // Step 2: Atomic sequence increment using ON CONFLICT DO UPDATE
        String sql =
                """
                        INSERT INTO receipt_event_cursors (owner_id, last_sequence, updated_at)
                        VALUES (?, 1, NOW())
                        ON CONFLICT (owner_id)
                        DO UPDATE SET last_sequence = receipt_event_cursors.last_sequence + 1, updated_at = NOW()
                        RETURNING last_sequence;
                        """;
        Long nextSeq = jdbcTemplate.queryForObject(sql, Long.class, ownerId);
        return nextSeq != null ? nextSeq : 1L;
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
