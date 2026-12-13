package com.autoapplicant.adapter.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.autoapplicant.adapter.security.SecurityContextHelper;
import com.autoapplicant.adapter.web.controller.SpokenLanguageController;
import com.autoapplicant.domain.common.AccountExistsException;
import com.autoapplicant.domain.common.NotFoundException;
import com.autoapplicant.domain.user.LinkedInLinkRefusal;
import com.autoapplicant.domain.user.LinkedInLinkRefusedException;
import com.autoapplicant.port.in.auth.ProvisionFirebaseUserUseCase;
import com.autoapplicant.port.in.auth.ResolveLinkedInUserUseCase;
import com.autoapplicant.port.in.user.ManageSpokenLanguagesUseCase;
import com.autoapplicant.port.out.document.DocumentRendererBusyException;
import com.google.firebase.auth.FirebaseAuth;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Client mistakes are 4xx, not "Internal server error". */
@WebMvcTest(controllers = SpokenLanguageController.class)
@AutoConfigureMockMvc(addFilters = false)
class GlobalExceptionHandlerTest {

    private static final String BASE = "/api/v1/profile/languages";
    private static final String LANGUAGE = "{\"language\":\"Danish\",\"proficiency\":\"FLUENT\"}";

    @Autowired MockMvc mvc;

    @MockitoBean ManageSpokenLanguagesUseCase service;
    @MockitoBean SecurityContextHelper        secCtx;
    @MockitoBean ProvisionFirebaseUserUseCase provisionUser;
    @MockitoBean ResolveLinkedInUserUseCase   resolveLinkedInUser;
    @MockitoBean FirebaseAuth                 firebaseAuth;

    UUID userId = UUID.randomUUID();
    UUID id = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(secCtx.getCurrentUserId()).thenReturn(userId);
    }

    @Test
    void malformed_json_is_400() throws Exception {
        mvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
    }

    @Test
    void a_path_id_that_is_not_a_uuid_is_400() throws Exception {
        mvc.perform(delete(BASE + "/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void an_unsupported_method_is_405() throws Exception {
        mvc.perform(patch(BASE + "/" + id))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
    }

    @Test
    void an_unknown_route_is_404() throws Exception {
        mvc.perform(get("/api/v1/no-such-thing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void an_unsupported_content_type_is_415() throws Exception {
        mvc.perform(put(BASE + "/" + id).contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void a_record_the_caller_does_not_own_is_404() throws Exception {
        when(service.save(any())).thenThrow(new NotFoundException("Language not found"));

        mvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON).content(LANGUAGE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Language not found"));
    }

    @Test
    void an_email_held_by_another_account_is_409_with_a_code_the_client_can_match() throws Exception {
        when(service.getLanguages(eq(userId))).thenThrow(new AccountExistsException());

        mvc.perform(get(BASE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_EXISTS"));
    }

    @Test
    void a_refused_linkedin_link_is_409_with_a_code_naming_the_reason() throws Exception {
        when(service.getLanguages(eq(userId))).thenThrow(
                new LinkedInLinkRefusedException(LinkedInLinkRefusal.LINKED_ELSEWHERE));

        mvc.perform(get(BASE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LINKEDIN_LINKED_ELSEWHERE"));
    }

    @Test
    void other_conflicts_carry_no_code() throws Exception {
        when(service.getLanguages(eq(userId))).thenThrow(new IllegalStateException("collided"));

        mvc.perform(get(BASE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").doesNotExist());
    }

    /** Bug caught: a busy renderer surfaces as a 500, so the client shows a failure, not "try again". */
    @Test
    void a_busy_renderer_is_429_with_a_code_the_client_can_match() throws Exception {
        when(service.getLanguages(eq(userId))).thenThrow(new DocumentRendererBusyException("busy"));

        mvc.perform(get(BASE))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(DocumentRendererBusyException.CODE));
    }

    @Test
    void access_denied_is_403() throws Exception {
        when(service.getLanguages(eq(userId))).thenThrow(new AccessDeniedException("Access Denied"));

        mvc.perform(get(BASE)).andExpect(status().isForbidden());
    }

    @Test
    void a_genuine_failure_is_still_a_500_without_details() throws Exception {
        when(service.getLanguages(eq(userId))).thenThrow(new RuntimeException("db password is hunter2"));

        mvc.perform(get(BASE))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Internal server error"));
    }
}
