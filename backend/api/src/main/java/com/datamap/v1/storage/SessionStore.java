package com.datamap.v1.storage;

import com.datamap.v1.config.V1RuleConfig;
import com.datamap.v1.exception.V1ApiException;
import com.datamap.v1.exception.V1ErrorCode;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * In-memory session store with 128-bit URL-safe IDs, per-session locking,
 * and 30-minute sliding TTL cleanup.
 */
@Component
public class SessionStore {

    private static final SecureRandom RNG = new SecureRandom();
    private final Map<String, SessionData> sessions = new ConcurrentHashMap<>();
    private final Duration ttl;

    public SessionStore(V1RuleConfig ruleConfig) {
        this.ttl = Duration.ofMinutes(ruleConfig.getLimits().sessionTtlMinutes());
    }

    public SessionData createSession() {
        byte[] bytes = new byte[16];
        RNG.nextBytes(bytes);
        String id = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant expires = now.plus(ttl);
        SessionData data = new SessionData(id, now, expires);
        sessions.put(id, data);
        return data;
    }

    /**
     * Executes work under the session's non-blocking lock, extending the sliding expiry.
     * Throws 404 SESSION_GONE if missing/expired, or 409 OPERATION_IN_PROGRESS if already locked.
     */
    public <T> T withSession(String sessionId, Function<SessionData, T> action) {
        SessionData session = getActiveSessionOrThrow(sessionId);
        if (!session.getLock().tryLock()) {
            throw new V1ApiException(
                V1ErrorCode.STATE_CONFLICT,
                "Another operation is currently running on this session.",
                Map.of("reason", "OPERATION_IN_PROGRESS")
            );
        }
        try {
            if (session.getState() == SessionState.GONE || isExpired(session)) {
                purgeAndRemove(sessionId, session);
                throw new V1ApiException(V1ErrorCode.SESSION_GONE, "Session has expired or been deleted.");
            }
            session.setExpiresAt(Instant.now().truncatedTo(ChronoUnit.SECONDS).plus(ttl));
            return action.apply(session);
        } finally {
            session.getLock().unlock();
        }
    }

    /**
     * Read-only access for safe operations such as replay, snapshot, or download while still extending TTL.
     */
    public <T> T withSessionRead(String sessionId, Function<SessionData, T> action) {
        return withSession(sessionId, action);
    }

    public void deleteSession(String sessionId) {
        SessionData session = sessions.get(sessionId);
        if (session == null || session.getState() == SessionState.GONE || isExpired(session)) {
            if (session != null) {
                purgeAndRemove(sessionId, session);
            }
            throw new V1ApiException(V1ErrorCode.SESSION_GONE, "Session does not exist or was already deleted.");
        }
        if (!session.getLock().tryLock()) {
            throw new V1ApiException(
                V1ErrorCode.STATE_CONFLICT,
                "Cannot delete session while an operation is in progress.",
                Map.of("reason", "OPERATION_IN_PROGRESS")
            );
        }
        try {
            purgeAndRemove(sessionId, session);
        } finally {
            session.getLock().unlock();
        }
    }

    public SessionData getActiveSessionOrThrow(String sessionId) {
        SessionData session = sessions.get(sessionId);
        if (session == null || session.getState() == SessionState.GONE || isExpired(session)) {
            if (session != null) {
                purgeAndRemove(sessionId, session);
            }
            throw new V1ApiException(V1ErrorCode.SESSION_GONE, "Session has expired or does not exist.");
        }
        return session;
    }

    @Scheduled(fixedDelay = 60_000L)
    public void sweepExpiredSessions() {
        for (Map.Entry<String, SessionData> entry : sessions.entrySet()) {
            SessionData data = entry.getValue();
            if (isExpired(data) || data.getState() == SessionState.GONE) {
                if (data.getLock().tryLock()) {
                    try {
                        purgeAndRemove(entry.getKey(), data);
                    } finally {
                        data.getLock().unlock();
                    }
                }
            }
        }
    }

    /**
     * Helper for tests to force expiry deterministically.
     */
    public void expireImmediatelyForTest(String sessionId) {
        SessionData data = sessions.get(sessionId);
        if (data != null) {
            data.setExpiresAt(Instant.now().minusSeconds(5));
        }
    }

    private boolean isExpired(SessionData session) {
        return Instant.now().isAfter(session.getExpiresAt());
    }

    private void purgeAndRemove(String sessionId, SessionData session) {
        session.purgeAll();
        sessions.remove(sessionId, session);
    }
}
