package com.autoapplicant.domain.user;

/**
 * A link or unlink the user can act on was refused. The web layer answers 409 with {@link #code()}
 * so the client can explain which one.
 */
public class LinkedInLinkRefusedException extends RuntimeException {

  private final LinkedInLinkRefusal refusal;

  public LinkedInLinkRefusedException(LinkedInLinkRefusal refusal) {
    super("LinkedIn link refused: " + refusal);
    this.refusal = refusal;
  }

  public LinkedInLinkRefusal refusal() {
    return refusal;
  }

  public String code() {
    return "LINKEDIN_" + refusal.name();
  }
}
