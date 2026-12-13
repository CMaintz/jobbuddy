package com.autoapplicant.port.out.auth;

import com.autoapplicant.domain.user.LinkedInAuthorization;
import com.autoapplicant.domain.user.LinkedInIdentity;

/** LinkedIn's OAuth/OIDC endpoints. */
public interface LinkedInOAuthPort {

  /**
   * Redeems the authorization code and reads the member's identity.
   *
   * @throws IllegalStateException when LinkedIn issues no access token or returns no userinfo
   */
  LinkedInIdentity fetchIdentity(LinkedInAuthorization authorization);
}
