package com.autoapplicant.usecase.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.autoapplicant.adapter.security.InMemoryLinkedInLinkStates;
import com.autoapplicant.domain.user.LinkedInAuthorization;
import com.autoapplicant.domain.user.LinkedInIdentity;
import com.autoapplicant.domain.user.LinkedInLinkRefusal;
import com.autoapplicant.domain.user.LinkedInLinkRefusedException;
import com.autoapplicant.domain.user.User;
import com.autoapplicant.domain.user.UserRole;
import com.autoapplicant.port.out.auth.LinkedInOAuthPort;
import com.autoapplicant.port.out.security.IdentityProviderPort;
import com.autoapplicant.port.out.user.UserRepositoryPort;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

/** Runs against the real state store: replay and ownership are properties of the store's use. */
@ExtendWith(MockitoExtension.class)
class LinkedInLinkServiceTest {

  private static final LinkedInAuthorization AUTHORIZATION =
      new LinkedInAuthorization("code-1", "https://app.example.com/auth/linkedin/callback");
  private static final String MEMBER = "member-1";

  @Mock UserRepositoryPort userRepo;
  @Mock LinkedInOAuthPort linkedIn;
  @Mock IdentityProviderPort identityProvider;

  MovableClock clock = new MovableClock();
  LinkedInLinkService service;
  UUID alice = UUID.randomUUID();
  UUID mallory = UUID.randomUUID();

  @BeforeEach
  void setUp() {
    service =
        new LinkedInLinkService(
            userRepo, linkedIn, new InMemoryLinkedInLinkStates(clock), identityProvider);
  }

  @Test
  void links_the_linkedin_account_to_the_user_who_started_the_link() {
    String state = service.startLink(alice);
    stubLinkedInMember();
    when(userRepo.findById(alice)).thenReturn(Optional.of(user(alice, null, "google-uid")));
    when(userRepo.findByLinkedinId(MEMBER)).thenReturn(Optional.empty());

    service.completeLink(alice, state, AUTHORIZATION);

    ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
    verify(userRepo).save(saved.capture());
    assertThat(saved.getValue().id()).isEqualTo(alice);
    assertThat(saved.getValue().linkedinId()).isEqualTo(MEMBER);
    assertThat(saved.getValue().firebaseUid()).isEqualTo("google-uid");
  }

  @Test
  void refuses_a_state_issued_to_another_user_without_redeeming_the_code() {
    // Login CSRF: Mallory starts a link, then gets Alice's browser to finish it, which would
    // attach Mallory's LinkedIn to Alice's account and give Mallory a way into it.
    String mallorysState = service.startLink(mallory);

    assertThatThrownBy(() -> service.completeLink(alice, mallorysState, AUTHORIZATION))
        .isInstanceOf(SecurityException.class);

    verifyNoInteractions(linkedIn);
    verify(userRepo, never()).save(any());
  }

  @Test
  void refuses_a_state_that_was_already_used() {
    String state = service.startLink(alice);
    stubLinkedInMember();
    when(userRepo.findById(alice)).thenReturn(Optional.of(user(alice, null, "google-uid")));
    when(userRepo.findByLinkedinId(MEMBER)).thenReturn(Optional.empty());
    service.completeLink(alice, state, AUTHORIZATION);

    assertThatThrownBy(() -> service.completeLink(alice, state, AUTHORIZATION))
        .isInstanceOf(SecurityException.class);

    verify(linkedIn).fetchIdentity(AUTHORIZATION);
  }

  @Test
  void refuses_an_expired_state() {
    String state = service.startLink(alice);
    clock.advance(InMemoryLinkedInLinkStates.LIFETIME.plusSeconds(1));

    assertThatThrownBy(() -> service.completeLink(alice, state, AUTHORIZATION))
        .isInstanceOf(SecurityException.class);

    verifyNoInteractions(linkedIn);
  }

  @Test
  void refuses_a_linkedin_account_already_linked_to_another_user() {
    String state = service.startLink(alice);
    stubLinkedInMember();
    when(userRepo.findById(alice)).thenReturn(Optional.of(user(alice, null, "google-uid")));
    when(userRepo.findByLinkedinId(MEMBER))
        .thenReturn(Optional.of(user(mallory, MEMBER, "linkedin:" + MEMBER)));

    assertThatThrownBy(() -> service.completeLink(alice, state, AUTHORIZATION))
        .isInstanceOfSatisfying(
            LinkedInLinkRefusedException.class,
            e -> assertThat(e.refusal()).isEqualTo(LinkedInLinkRefusal.LINKED_ELSEWHERE));

    verify(userRepo, never()).save(any());
  }

  @Test
  void a_concurrent_link_of_the_same_linkedin_account_is_refused_as_linked_elsewhere() {
    String state = service.startLink(alice);
    stubLinkedInMember();
    when(userRepo.findById(alice)).thenReturn(Optional.of(user(alice, null, "google-uid")));
    when(userRepo.findByLinkedinId(MEMBER)).thenReturn(Optional.empty());
    when(userRepo.save(any())).thenThrow(new DataIntegrityViolationException("idx_users_linkedin_id"));

    assertThatThrownBy(() -> service.completeLink(alice, state, AUTHORIZATION))
        .isInstanceOfSatisfying(
            LinkedInLinkRefusedException.class,
            e -> assertThat(e.refusal()).isEqualTo(LinkedInLinkRefusal.LINKED_ELSEWHERE));
  }

  @Test
  void refuses_to_replace_a_different_linkedin_account_the_user_already_linked() {
    String state = service.startLink(alice);
    stubLinkedInMember();
    when(userRepo.findById(alice)).thenReturn(Optional.of(user(alice, "older-member", "g-uid")));
    when(userRepo.findByLinkedinId(MEMBER)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.completeLink(alice, state, AUTHORIZATION))
        .isInstanceOfSatisfying(
            LinkedInLinkRefusedException.class,
            e -> assertThat(e.refusal()).isEqualTo(LinkedInLinkRefusal.ANOTHER_ALREADY_LINKED));

    verify(userRepo, never()).save(any());
  }

  @Test
  void unlinks_when_the_user_can_still_sign_in_another_way() {
    when(userRepo.findById(alice)).thenReturn(Optional.of(user(alice, MEMBER, "google-uid")));
    when(identityProvider.hasOwnSignInMethod("google-uid")).thenReturn(true);

    service.unlink(alice);

    ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
    verify(userRepo).save(saved.capture());
    assertThat(saved.getValue().linkedinId()).isNull();
  }

  @Test
  void refuses_to_unlink_linkedin_when_it_is_the_only_way_in() {
    String uid = "linkedin:" + MEMBER;
    when(userRepo.findById(alice)).thenReturn(Optional.of(user(alice, MEMBER, uid)));
    when(identityProvider.hasOwnSignInMethod(uid)).thenReturn(false);

    assertThatThrownBy(() -> service.unlink(alice))
        .isInstanceOfSatisfying(
            LinkedInLinkRefusedException.class,
            e -> assertThat(e.refusal()).isEqualTo(LinkedInLinkRefusal.ONLY_SIGN_IN_METHOD));

    verify(userRepo, never()).save(any());
  }

  @Test
  void refuses_to_unlink_a_legacy_linkedin_account_with_no_firebase_account_yet() {
    when(userRepo.findById(alice)).thenReturn(Optional.of(user(alice, MEMBER, null)));

    assertThatThrownBy(() -> service.unlink(alice))
        .isInstanceOf(LinkedInLinkRefusedException.class);

    verify(userRepo, never()).save(any());
  }

  private void stubLinkedInMember() {
    when(linkedIn.fetchIdentity(AUTHORIZATION))
        .thenReturn(new LinkedInIdentity(MEMBER, "someone@example.com", false, "Some One"));
  }

  private static User user(UUID id, String linkedinId, String firebaseUid) {
    return new User(
        id,
        id + "@example.com",
        null,
        linkedinId,
        firebaseUid,
        UserRole.USER,
        true,
        true,
        Instant.EPOCH,
        Instant.EPOCH);
  }

  /** A clock the test moves forward, to reach a state's expiry without waiting for it. */
  private static final class MovableClock extends Clock {
    private Instant now = Instant.parse("2026-01-01T00:00:00Z");

    void advance(Duration by) {
      now = now.plus(by);
    }

    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }
}
