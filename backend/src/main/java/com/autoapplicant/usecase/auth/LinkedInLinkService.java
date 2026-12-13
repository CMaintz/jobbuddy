package com.autoapplicant.usecase.auth;

import com.autoapplicant.domain.common.NotFoundException;
import com.autoapplicant.domain.user.LinkedInAuthorization;
import com.autoapplicant.domain.user.LinkedInLinkRefusal;
import com.autoapplicant.domain.user.LinkedInLinkRefusedException;
import com.autoapplicant.domain.user.User;
import com.autoapplicant.port.in.auth.LinkLinkedInUseCase;
import com.autoapplicant.port.out.auth.LinkedInLinkStatePort;
import com.autoapplicant.port.out.auth.LinkedInOAuthPort;
import com.autoapplicant.port.out.security.IdentityProviderPort;
import com.autoapplicant.port.out.user.UserRepositoryPort;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * The user proves both sides: they are signed in to their account, and LinkedIn authenticates them
 * as the member. LinkedIn's email plays no part, since LinkedIn is not authoritative for it.
 */
@Service
public class LinkedInLinkService implements LinkLinkedInUseCase {

  private final UserRepositoryPort userRepo;
  private final LinkedInOAuthPort linkedIn;
  private final LinkedInLinkStatePort states;
  private final IdentityProviderPort identityProvider;

  public LinkedInLinkService(
      UserRepositoryPort userRepo,
      LinkedInOAuthPort linkedIn,
      LinkedInLinkStatePort states,
      IdentityProviderPort identityProvider) {
    this.userRepo = userRepo;
    this.linkedIn = linkedIn;
    this.states = states;
    this.identityProvider = identityProvider;
  }

  @Override
  public String startLink(UUID userId) {
    return states.issue(userId);
  }

  /**
   * The state is checked before the code is redeemed, so a callback forged into another user's
   * browser never gets as far as LinkedIn.
   */
  @Override
  public void completeLink(UUID userId, String state, LinkedInAuthorization authorization) {
    if (!states.consume(userId, state)) {
      throw new SecurityException("This LinkedIn link request is invalid or has expired");
    }
    String member = linkedIn.fetchIdentity(authorization).sub();
    link(find(userId), member);
  }

  /** Linking the member the user already has is a no-op, so a repeated link just succeeds. */
  private void link(User user, String member) {
    Optional<User> holder = userRepo.findByLinkedinId(member);
    if (holder.isPresent()) {
      if (holder.get().id().equals(user.id())) {
        return;
      }
      throw new LinkedInLinkRefusedException(LinkedInLinkRefusal.LINKED_ELSEWHERE);
    }
    if (user.linkedinId() != null) {
      throw new LinkedInLinkRefusedException(LinkedInLinkRefusal.ANOTHER_ALREADY_LINKED);
    }
    saveLink(user, member);
  }

  /**
   * An account created by LinkedIn sign-in has no other way in, and with the link gone LinkedIn
   * sign-in would refuse its email as taken, so it must keep the link.
   */
  @Override
  public void unlink(UUID userId) {
    User user = find(userId);
    if (user.linkedinId() == null) {
      return;
    }
    if (user.firebaseUid() == null || !identityProvider.hasOwnSignInMethod(user.firebaseUid())) {
      throw new LinkedInLinkRefusedException(LinkedInLinkRefusal.ONLY_SIGN_IN_METHOD);
    }
    userRepo.save(withLinkedinId(user, null));
  }

  @Override
  public boolean isLinked(UUID userId) {
    return find(userId).linkedinId() != null;
  }

  /** The unique index on linkedin_id settles a race with another account linking the member. */
  private void saveLink(User user, String member) {
    try {
      userRepo.save(withLinkedinId(user, member));
    } catch (DataIntegrityViolationException concurrentLink) {
      throw new LinkedInLinkRefusedException(LinkedInLinkRefusal.LINKED_ELSEWHERE);
    }
  }

  private User find(UUID userId) {
    return userRepo.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
  }

  private static User withLinkedinId(User user, String linkedinId) {
    return new User(
        user.id(),
        user.email(),
        user.googleId(),
        linkedinId,
        user.firebaseUid(),
        user.role(),
        user.emailVerified(),
        user.onboardingComplete(),
        user.createdAt(),
        user.updatedAt());
  }
}
