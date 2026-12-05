package com.autoapplicant.adapter.security;

import com.autoapplicant.port.out.auth.LinkedInLinkStatePort;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Keyed by the user, so a state is only ever looked up for the user presenting it and each user
 * holds at most one. In memory: the hosted backend runs as a single instance, and a restart only
 * costs a pending link a retry. Running more than one instance needs a shared store instead.
 */
@Component
public class InMemoryLinkedInLinkStates implements LinkedInLinkStatePort {

  /** Long enough to sign in to LinkedIn and approve, short enough that a leaked URL goes stale. */
  public static final Duration LIFETIME = Duration.ofMinutes(10);

  private static final int STATE_BYTES = 32;

  private final SecureRandom random = new SecureRandom();
  private final Map<UUID, PendingState> pending = new ConcurrentHashMap<>();
  private final Clock clock;

  public InMemoryLinkedInLinkStates(Clock clock) {
    this.clock = clock;
  }

  @Override
  public String issue(UUID userId) {
    byte[] bytes = new byte[STATE_BYTES];
    random.nextBytes(bytes);
    String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    pending.put(userId, new PendingState(state, clock.instant().plus(LIFETIME)));
    return state;
  }

  @Override
  public boolean consume(UUID userId, String state) {
    PendingState expected = pending.remove(userId);
    return expected != null
        && state != null
        && clock.instant().isBefore(expected.expiresAt())
        && MessageDigest.isEqual(bytes(expected.state()), bytes(state));
  }

  private static byte[] bytes(String value) {
    return value.getBytes(StandardCharsets.UTF_8);
  }

  private record PendingState(String state, Instant expiresAt) {}
}
