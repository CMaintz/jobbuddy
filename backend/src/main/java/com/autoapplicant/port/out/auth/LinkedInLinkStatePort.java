package com.autoapplicant.port.out.auth;

import java.util.UUID;

/** The pending OAuth states of signed-in users linking LinkedIn (RFC 6749 section 10.12). */
public interface LinkedInLinkStatePort {

  /** Issues a fresh unguessable state for {@code userId}, replacing any pending one. */
  String issue(UUID userId);

  /**
   * True only when {@code state} is the unexpired state pending for {@code userId}. The user's
   * pending state is removed either way, so no state is ever accepted twice.
   */
  boolean consume(UUID userId, String state);
}
