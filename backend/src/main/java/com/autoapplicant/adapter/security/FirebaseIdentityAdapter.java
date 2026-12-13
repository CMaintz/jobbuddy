package com.autoapplicant.adapter.security;

import com.autoapplicant.domain.common.AccountExistsException;
import com.autoapplicant.port.out.security.IdentityProviderPort;
import com.google.firebase.auth.AuthErrorCode;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.UserRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!desktop")
public class FirebaseIdentityAdapter implements IdentityProviderPort {

  private final FirebaseAuth firebaseAuth;

  public FirebaseIdentityAdapter(FirebaseAuth firebaseAuth) {
    this.firebaseAuth = firebaseAuth;
  }

  @Override
  public boolean emailInUse(String email) {
    try {
      firebaseAuth.getUserByEmail(email);
      return true;
    } catch (FirebaseAuthException e) {
      if (e.getAuthErrorCode() == AuthErrorCode.USER_NOT_FOUND) {
        return false;
      }
      throw new IllegalStateException("Could not look up the Firebase account", e);
    }
  }

  @Override
  public void provisionVerifiedAccount(String uid, String email, String displayName) {
    try {
      if (exists(uid)) {
        firebaseAuth.updateUser(
            new UserRecord.UpdateRequest(uid).setEmail(email).setEmailVerified(true));
      } else {
        firebaseAuth.createUser(createRequest(uid, email, displayName));
      }
    } catch (FirebaseAuthException e) {
      if (e.getAuthErrorCode() == AuthErrorCode.EMAIL_ALREADY_EXISTS) {
        throw new AccountExistsException();
      }
      throw new IllegalStateException("Could not provision the Firebase account", e);
    }
  }

  /**
   * An account the server created for a LinkedIn sign-in has no provider entries: it is reachable
   * only through custom tokens. A password (set by a reset) or a Google sign-in adds one.
   */
  @Override
  public boolean hasOwnSignInMethod(String uid) {
    try {
      return firebaseAuth.getUser(uid).getProviderData().length > 0;
    } catch (FirebaseAuthException e) {
      if (e.getAuthErrorCode() == AuthErrorCode.USER_NOT_FOUND) {
        return false;
      }
      throw new IllegalStateException("Could not look up the Firebase account", e);
    }
  }

  @Override
  public void deleteAccount(String uid) {
    try {
      firebaseAuth.deleteUser(uid);
    } catch (FirebaseAuthException e) {
      throw new IllegalStateException("Could not delete the Firebase account", e);
    }
  }

  private boolean exists(String uid) throws FirebaseAuthException {
    try {
      firebaseAuth.getUser(uid);
      return true;
    } catch (FirebaseAuthException e) {
      if (e.getAuthErrorCode() == AuthErrorCode.USER_NOT_FOUND) {
        return false;
      }
      throw e;
    }
  }

  private static UserRecord.CreateRequest createRequest(
      String uid, String email, String displayName) {
    UserRecord.CreateRequest create =
        new UserRecord.CreateRequest().setUid(uid).setEmail(email).setEmailVerified(true);
    if (displayName != null && !displayName.isBlank()) {
      create.setDisplayName(displayName);
    }
    return create;
  }
}
