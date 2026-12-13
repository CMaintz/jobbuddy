package com.autoapplicant.port.in.auth;

import com.autoapplicant.domain.user.User;

/**
 * A resolved LinkedIn sign-in.
 *
 * @param user the member's account
 * @param firebaseUid the Firebase account to mint the sign-in token for
 */
public record LinkedInSignIn(User user, String firebaseUid) {}
