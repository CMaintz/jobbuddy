package com.autoapplicant.port.in.auth;

import com.autoapplicant.domain.user.LinkedInAuthorization;
import java.util.UUID;

/**
 * Links a LinkedIn account to a user who is already signed in by another method, so LinkedIn
 * sign-in then finds them by their LinkedIn id. Sign-in itself never links an existing account,
 * because LinkedIn's email does not prove who owns it.
 */
public interface LinkLinkedInUseCase {

  /**
   * Starts a link for {@code userId} and returns the OAuth {@code state} to send to LinkedIn. The
   * state is bound to this user, single use and short-lived; starting again replaces it.
   */
  String startLink(UUID userId);

  /**
   * Finishes the link the user started with {@link #startLink}.
   *
   * @throws SecurityException when {@code state} was not issued to this user, was already used, or
   *     has expired; the authorization code is then never redeemed
   * @throws com.autoapplicant.domain.user.LinkedInLinkRefusedException when the LinkedIn account is
   *     linked to another user, or this user already has a different one linked
   */
  void completeLink(UUID userId, String state, LinkedInAuthorization authorization);

  /**
   * Removes the user's LinkedIn link. Does nothing when none is linked.
   *
   * @throws com.autoapplicant.domain.user.LinkedInLinkRefusedException when LinkedIn is the only
   *     way the user can sign in
   */
  void unlink(UUID userId);

  boolean isLinked(UUID userId);
}
