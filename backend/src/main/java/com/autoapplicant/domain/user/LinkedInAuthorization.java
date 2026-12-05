package com.autoapplicant.domain.user;

/**
 * The authorization code LinkedIn redirected back with, and the redirect URI it was issued for
 * (LinkedIn only redeems the code against that same URI).
 */
public record LinkedInAuthorization(String code, String redirectUri) {}
