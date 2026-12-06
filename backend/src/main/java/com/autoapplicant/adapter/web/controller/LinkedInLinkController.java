package com.autoapplicant.adapter.web.controller;

import com.autoapplicant.adapter.security.SecurityContextHelper;
import com.autoapplicant.domain.user.LinkedInAuthorization;
import com.autoapplicant.port.in.auth.LinkLinkedInUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Linking LinkedIn to the signed-in account, so it can be used to sign in. Hosted only, like
 * LinkedIn sign-in itself.
 */
@RestController
@RequestMapping("/api/v1/users/me/linkedin")
@Tag(name = "Users")
@Profile("!desktop")
public class LinkedInLinkController {

  private final LinkLinkedInUseCase linkLinkedIn;
  private final SecurityContextHelper secCtx;

  public LinkedInLinkController(LinkLinkedInUseCase linkLinkedIn, SecurityContextHelper secCtx) {
    this.linkLinkedIn = linkLinkedIn;
    this.secCtx = secCtx;
  }

  @Operation(summary = "Whether a LinkedIn account is linked to the current user")
  @GetMapping
  public ResponseEntity<LinkStatus> status() {
    return ResponseEntity.ok(new LinkStatus(linkLinkedIn.isLinked(secCtx.getCurrentUserId())));
  }

  @Operation(summary = "Start linking LinkedIn; returns the OAuth state to send to LinkedIn")
  @PostMapping("/link-state")
  public ResponseEntity<LinkState> start() {
    return ResponseEntity.ok(new LinkState(linkLinkedIn.startLink(secCtx.getCurrentUserId())));
  }

  @Operation(summary = "Finish linking LinkedIn with the code LinkedIn redirected back with")
  @ApiResponse(responseCode = "204", description = "Linked")
  @ApiResponse(
      responseCode = "403",
      description = "The state was not issued to this user, was already used, or has expired")
  @ApiResponse(
      responseCode = "409",
      description =
          "LINKEDIN_LINKED_ELSEWHERE: linked to another account; LINKEDIN_ANOTHER_ALREADY_LINKED:"
              + " unlink the current LinkedIn account first")
  @PutMapping
  public ResponseEntity<Void> complete(@RequestBody CompleteLinkRequest request) {
    linkLinkedIn.completeLink(
        secCtx.getCurrentUserId(),
        request.state(),
        new LinkedInAuthorization(request.code(), request.redirectUri()));
    return ResponseEntity.noContent().build();
  }

  @Operation(summary = "Unlink LinkedIn from the current user")
  @ApiResponse(responseCode = "204", description = "Unlinked, or nothing was linked")
  @ApiResponse(
      responseCode = "409",
      description = "LINKEDIN_ONLY_SIGN_IN_METHOD: LinkedIn is the account's only way in")
  @DeleteMapping
  public ResponseEntity<Void> unlink() {
    linkLinkedIn.unlink(secCtx.getCurrentUserId());
    return ResponseEntity.noContent().build();
  }

  record LinkStatus(boolean linked) {}

  record LinkState(String state) {}

  record CompleteLinkRequest(String code, String redirectUri, String state) {}
}
