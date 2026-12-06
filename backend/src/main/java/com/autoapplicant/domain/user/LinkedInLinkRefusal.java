package com.autoapplicant.domain.user;

/** Why a signed-in user's request to link or unlink LinkedIn was refused. */
public enum LinkedInLinkRefusal {
  /** The LinkedIn account is already linked to a different JobBuddy account. */
  LINKED_ELSEWHERE,
  /** The user already has a different LinkedIn account linked and must unlink it first. */
  ANOTHER_ALREADY_LINKED,
  /** LinkedIn is the account's only way to sign in, so unlinking it would lock the user out. */
  ONLY_SIGN_IN_METHOD
}
