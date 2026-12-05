package com.autoapplicant.adapter.security;

import com.autoapplicant.config.AppProperties;
import com.autoapplicant.domain.user.LinkedInAuthorization;
import com.autoapplicant.domain.user.LinkedInIdentity;
import com.autoapplicant.port.out.auth.LinkedInOAuthPort;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

/** LinkedIn's OAuth code exchange and OIDC userinfo, shared by sign-in and account linking. */
@Component
public class LinkedInOAuthClient implements LinkedInOAuthPort {

  private static final String TOKEN_URL = "https://www.linkedin.com/oauth/v2/accessToken";
  private static final String USERINFO_URL = "https://api.linkedin.com/v2/userinfo";

  /** LinkedIn answers both calls with a JSON object; typed so the body needs no unchecked cast. */
  private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT =
      new ParameterizedTypeReference<>() {};

  private final AppProperties appProperties;
  private final RestTemplate restTemplate;

  public LinkedInOAuthClient(AppProperties appProperties) {
    this.appProperties = appProperties;
    this.restTemplate = new RestTemplate();
  }

  @Override
  public LinkedInIdentity fetchIdentity(LinkedInAuthorization authorization) {
    String accessToken = exchangeCodeForToken(authorization);
    return LinkedInUserInfo.toIdentity(fetchUserInfo(accessToken));
  }

  private String exchangeCodeForToken(LinkedInAuthorization authorization) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
    HttpEntity<MultiValueMap<String, String>> entity =
        new HttpEntity<>(tokenRequestForm(authorization), headers);
    ResponseEntity<Map<String, Object>> response =
        restTemplate.exchange(TOKEN_URL, HttpMethod.POST, entity, JSON_OBJECT);

    Map<String, Object> responseBody = response.getBody();
    if (responseBody == null || !responseBody.containsKey("access_token")) {
      throw new IllegalStateException("Failed to obtain LinkedIn access token");
    }
    return (String) responseBody.get("access_token");
  }

  private MultiValueMap<String, String> tokenRequestForm(LinkedInAuthorization authorization) {
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "authorization_code");
    form.add("code", authorization.code());
    form.add("redirect_uri", authorization.redirectUri());
    form.add("client_id", appProperties.getLinkedin().getClientId());
    form.add("client_secret", appProperties.getLinkedin().getClientSecret());
    return form;
  }

  private Map<String, Object> fetchUserInfo(String accessToken) {
    HttpHeaders headers = new HttpHeaders();
    headers.set("Authorization", "Bearer " + accessToken);
    HttpEntity<Void> entity = new HttpEntity<>(headers);

    ResponseEntity<Map<String, Object>> response =
        restTemplate.exchange(USERINFO_URL, HttpMethod.GET, entity, JSON_OBJECT);

    Map<String, Object> responseBody = response.getBody();
    if (responseBody == null) {
      throw new IllegalStateException("Empty userinfo response from LinkedIn");
    }
    return responseBody;
  }
}
