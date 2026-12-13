package com.autoapplicant.adapter.web.controller;

import com.autoapplicant.domain.user.LinkedInAuthorization;
import com.autoapplicant.port.in.auth.LinkedInSignIn;
import com.autoapplicant.port.in.auth.ResolveLinkedInUserUseCase;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * LinkedIn sign-in, which ends in a Firebase custom token. Hosted only: the desktop profile has
 * no Firebase project and signs its one user in with the shell's token instead.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
@Profile("!desktop")
public class LinkedInAuthController {

  private final ResolveLinkedInUserUseCase resolveLinkedInUser;
  private final FirebaseAuth firebaseAuth;

  public LinkedInAuthController(
      ResolveLinkedInUserUseCase resolveLinkedInUser, FirebaseAuth firebaseAuth) {
    this.resolveLinkedInUser = resolveLinkedInUser;
    this.firebaseAuth = firebaseAuth;
  }

  /**
   * LinkedIn OAuth callback: exchanges the authorization code, resolves the user, and returns a
   * Firebase Custom Token. The frontend then calls signInWithCustomToken(auth, customToken) to get
   * a proper Firebase ID token.
   */
  @Operation(summary = "LinkedIn OAuth callback, returns Firebase token")
  @ApiResponse(
      responseCode = "403",
      description = "LinkedIn has not verified the email and no account is linked yet")
  @ApiResponse(
      responseCode = "409",
      description = "ACCOUNT_EXISTS: another account already holds this email")
  @PostMapping("/linkedin")
  public ResponseEntity<Map<String, String>> linkedInCallback(
      @RequestBody LinkedInCallbackRequest request) {

    LinkedInSignIn signIn =
        resolveLinkedInUser.signIn(
            new LinkedInAuthorization(request.code(), request.redirectUri()));

    try {
      String customToken =
          firebaseAuth.createCustomToken(
              signIn.firebaseUid(), Map.of("role", signIn.user().role().name()));
      return ResponseEntity.ok(Map.of("customToken", customToken));
    } catch (FirebaseAuthException e) {
      throw new IllegalStateException("Failed to create Firebase custom token", e);
    }
  }

  record LinkedInCallbackRequest(String code, String redirectUri) {}
}
