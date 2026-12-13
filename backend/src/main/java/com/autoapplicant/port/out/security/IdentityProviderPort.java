package com.autoapplicant.port.out.security;

/** The sign-in provider's account store (Firebase), as far as server-side sign-ins need it. */
public interface IdentityProviderPort {

  /** True when any provider account already holds this email, whatever the case. */
  boolean emailInUse(String email);

  /**
   * Creates the account {@code uid}, or updates it, so that it carries {@code email} as a verified
   * address. Never touches any other account.
   *
   * @param email an address the caller has already verified out of band
   * @throws com.autoapplicant.domain.common.AccountExistsException when a different account
   *     holds the email
   */
  void provisionVerifiedAccount(String uid, String email, String displayName);

  /**
   * True when the account {@code uid} can be signed into on its own (a password, or a federated
   * provider such as Google), not only through a token this server mints. False for an account
   * that does not exist.
   *
   * @throws IllegalStateException when the provider cannot be reached
   */
  boolean hasOwnSignInMethod(String uid);

  /**
   * Deletes the provider account {@code uid}.
   *
   * @throws IllegalStateException when the provider refuses or cannot be reached
   */
  void deleteAccount(String uid);
}
