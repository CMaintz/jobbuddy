package com.autoapplicant.adapter.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.autoapplicant.config.AppProperties;
import com.autoapplicant.domain.user.LinkedInAuthorization;
import com.autoapplicant.domain.user.LinkedInIdentity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

class LinkedInOAuthClientTest {

  private static final String TOKEN_URL = "https://www.linkedin.com/oauth/v2/accessToken";
  private static final String USERINFO_URL = "https://api.linkedin.com/v2/userinfo";
  private static final LinkedInAuthorization AUTHORIZATION =
      new LinkedInAuthorization("auth-code", "https://app.example.com/cb");

  LinkedInOAuthClient client;
  MockRestServiceServer linkedIn;

  @BeforeEach
  void setUp() {
    AppProperties appProperties = new AppProperties();
    appProperties.getLinkedin().setClientId("client-id-1");
    appProperties.getLinkedin().setClientSecret("client-secret-1");
    client = new LinkedInOAuthClient(appProperties);
    // The client builds its own RestTemplate; binding the mock server to that instance is the only
    // way to stand in for LinkedIn without changing production wiring.
    RestTemplate restTemplate = (RestTemplate) ReflectionTestUtils.getField(client, "restTemplate");
    linkedIn = MockRestServiceServer.bindTo(restTemplate).build();
  }

  @Test
  void redeems_the_code_and_reads_the_member() {
    expectTokenExchange()
        .andRespond(withSuccess("{\"access_token\":\"at-1\"}", MediaType.APPLICATION_JSON));
    linkedIn
        .expect(requestTo(USERINFO_URL))
        .andExpect(header("Authorization", "Bearer at-1"))
        .andRespond(withSuccess("{\"sub\":\"member-7\"}", MediaType.APPLICATION_JSON));

    LinkedInIdentity identity = client.fetchIdentity(AUTHORIZATION);

    assertThat(identity).isEqualTo(new LinkedInIdentity("member-7", null, false, ""));
    linkedIn.verify();
  }

  @Test
  void fails_without_reading_the_member_when_linkedin_issues_no_access_token() {
    expectTokenExchange()
        .andRespond(withSuccess("{\"error\":\"invalid_grant\"}", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> client.fetchIdentity(AUTHORIZATION))
        .isInstanceOf(IllegalStateException.class);
    linkedIn.verify();
  }

  private ResponseActions expectTokenExchange() {
    // Each field gets a distinct value so swapping any two of them fails.
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "authorization_code");
    form.add("code", "auth-code");
    form.add("redirect_uri", "https://app.example.com/cb");
    form.add("client_id", "client-id-1");
    form.add("client_secret", "client-secret-1");
    return linkedIn.expect(requestTo(TOKEN_URL)).andExpect(content().formData(form));
  }
}
