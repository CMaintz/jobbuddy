package com.autoapplicant.adapter.web.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.autoapplicant.adapter.security.FirebaseTokenFilter;
import com.autoapplicant.adapter.security.SecurityContextHelper;
import com.autoapplicant.domain.user.LinkedInAuthorization;
import com.autoapplicant.domain.user.User;
import com.autoapplicant.domain.user.UserRole;
import com.autoapplicant.port.in.auth.LinkedInSignIn;
import com.autoapplicant.port.in.auth.ProvisionFirebaseUserUseCase;
import com.autoapplicant.port.in.auth.ResolveLinkedInUserUseCase;
import com.autoapplicant.port.in.user.CompleteOnboardingUseCase;
import com.autoapplicant.port.in.user.GetUserProfileUseCase;
import com.google.firebase.auth.FirebaseAuth;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {AuthController.class, LinkedInAuthController.class})
@AutoConfigureMockMvc(addFilters = false)
class AuthControllerTest {

    private static final String CALLBACK_BODY = """
            {"code":"auth-code","redirectUri":"https://app.example.com/cb"}
            """;
    private static final LinkedInAuthorization AUTHORIZATION =
            new LinkedInAuthorization("auth-code", "https://app.example.com/cb");

    @Autowired MockMvc mvc;

    @MockitoBean GetUserProfileUseCase       getUserProfileUseCase;
    @MockitoBean ResolveLinkedInUserUseCase  resolveLinkedInUser;
    @MockitoBean CompleteOnboardingUseCase   completeOnboardingUseCase;
    @MockitoBean ProvisionFirebaseUserUseCase provisionUser;
    @MockitoBean SecurityContextHelper      secCtx;
    @MockitoBean FirebaseAuth               firebaseAuth;
    @MockitoBean FirebaseTokenFilter        firebaseTokenFilter;

    UUID userId = UUID.randomUUID();

    @Test
    void me_returns_user_info_for_authenticated_user() throws Exception {
        when(secCtx.getCurrentUserId()).thenReturn(userId);
        when(getUserProfileUseCase.getUser(userId)).thenReturn(Optional.of(user("firebase-uid")));

        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.email").value("alice@example.com"))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void me_returns_409_when_user_not_in_db() throws Exception {
        when(secCtx.getCurrentUserId()).thenReturn(userId);
        when(getUserProfileUseCase.getUser(userId)).thenReturn(Optional.empty());

        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isConflict());
    }

    @Test
    void linkedin_callback_mints_a_token_for_the_firebase_account_the_sign_in_resolved_to()
            throws Exception {
        when(resolveLinkedInUser.signIn(AUTHORIZATION))
                .thenReturn(new LinkedInSignIn(user(null), "linkedin:member-7"));
        when(firebaseAuth.createCustomToken(anyString(), anyMap())).thenReturn("custom-token");

        mvc.perform(post("/api/v1/auth/linkedin")
                        .contentType(MediaType.APPLICATION_JSON).content(CALLBACK_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customToken").value("custom-token"));

        verify(firebaseAuth).createCustomToken(eq("linkedin:member-7"), anyMap());
    }

    @Test
    void linkedin_callback_refused_for_an_unverified_email_is_403_and_never_mints_a_token()
            throws Exception {
        when(resolveLinkedInUser.signIn(any()))
                .thenThrow(new SecurityException("LinkedIn has not verified this email address"));

        mvc.perform(post("/api/v1/auth/linkedin")
                        .contentType(MediaType.APPLICATION_JSON).content(CALLBACK_BODY))
                .andExpect(status().isForbidden());

        verifyNoInteractions(firebaseAuth);
    }

    private User user(String firebaseUid) {
        return new User(userId, "alice@example.com", null, null, firebaseUid,
                UserRole.USER, true, true, Instant.now(), Instant.now());
    }
}
