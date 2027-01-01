package com.recordyourwork.security;

import com.recordyourwork.common.RateLimitExceededException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class RateLimitService {

    private final ConcurrentHashMap<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();
    private final int maxAttempts;
    private final long windowSeconds;

    public RateLimitService(
            @Value("${app.auth.rate-limit-max-attempts:10}") int maxAttempts,
            @Value("${app.auth.rate-limit-window-seconds:60}") long windowSeconds
    ) {
        this.maxAttempts = maxAttempts;
        this.windowSeconds = windowSeconds;
    }

    public void checkLimit(String action, String key) {
        String bucketKey = action + ":" + (key == null ? "unknown" : key);
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(windowSeconds);

        Deque<Instant> queue = attempts.computeIfAbsent(bucketKey, k -> new ArrayDeque<>());
        synchronized (queue) {
            while (!queue.isEmpty() && queue.peekFirst().isBefore(cutoff)) {
                queue.pollFirst();
            }
            if (queue.size() >= maxAttempts) {
                throw new RateLimitExceededException("Too many attempts. Please wait a moment and try again.");
            }
            queue.addLast(now);
        }
    }

    public void reset(String action, String key) {
        attempts.remove(action + ":" + (key == null ? "unknown" : key));
    }
}
