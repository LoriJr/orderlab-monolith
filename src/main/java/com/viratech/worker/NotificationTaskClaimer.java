package com.viratech.worker;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

@Component
@RequiredArgsConstructor
public class NotificationTaskClaimer {

    static final String CLAIM_SQL = """
            UPDATE notification_tasks t
               SET status = 'PROCESSING',
                   attempts = t.attempts + 1,
                   started_at = now(),
                   next_attempt_at = NULL
             WHERE t.id IN (
                   SELECT c.id
                     FROM notification_tasks c
                    WHERE (c.status = 'PENDING'
                           AND (c.next_attempt_at IS NULL OR c.next_attempt_at <= now()))
                       OR (c.status = 'PROCESSING'
                           AND c.started_at < now() - make_interval(secs => ?))
                    ORDER BY c.id
                    LIMIT ?
                      FOR UPDATE SKIP LOCKED)
            RETURNING t.id
            """;

    private final JdbcTemplate jdbcTemplate;

    public List<Long> claim(int limit, Duration lease) {
        if (limit <= 0) {
            return List.of();
        }
        double leaseSeconds = lease.toMillis() / 1000.0;
        return jdbcTemplate.queryForList(CLAIM_SQL, Long.class, leaseSeconds, limit);
    }
}
