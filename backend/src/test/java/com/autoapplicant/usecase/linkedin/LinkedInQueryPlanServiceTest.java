package com.autoapplicant.usecase.linkedin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.autoapplicant.domain.document.PromptComposition;
import com.autoapplicant.domain.document.structured.IdentityScrubber;
import com.autoapplicant.domain.linkedin.LinkedInQueryPlan;
import com.autoapplicant.domain.user.Profile;
import com.autoapplicant.port.out.ai.ChatProviderPort;
import com.autoapplicant.port.out.linkedin.LinkedInQueryPlanRepositoryPort;
import com.autoapplicant.port.out.skills.ProfileSkillRepositoryPort;
import com.autoapplicant.port.out.user.ProfileRepositoryPort;
import com.autoapplicant.usecase.document.CareerProfileContextService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

class LinkedInQueryPlanServiceTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final String LINKEDIN_URL = "https://www.linkedin.com/in/freja-testesen";
    private static final String EMAIL = "freja@example.dk";
    private static final String OWN_SITE = "freja-dev.dk";

    private final ChatProviderPort ai = mock(ChatProviderPort.class);
    private final ProfileRepositoryPort profiles = mock(ProfileRepositoryPort.class);
    private final LinkedInQueryPlanRepositoryPort plans = mock(LinkedInQueryPlanRepositoryPort.class);

    @Test
    void plannerPromptCarriesNoContactPastedIntoTheProfile() {
        when(profiles.findByUserId(USER_ID)).thenReturn(Optional.of(new Profile(UUID.randomUUID(),
                USER_ID, "Backend engineer, see " + LINKEDIN_URL,
                "Builds payment systems. Reach me at " + EMAIL + " or " + OWN_SITE + ".",
                7, List.of("Danish"),
                List.of(), null, null, null, null, null, Instant.now(), Instant.now())));
        when(ai.generateJson(any(PromptComposition.class))).thenReturn("{\"keywords\":[\"java\"]}");
        when(plans.save(any(LinkedInQueryPlan.class))).thenAnswer(call -> call.getArgument(0));
        CareerProfileContextService context = mock(CareerProfileContextService.class);
        when(context.scrubberFor(USER_ID)).thenReturn(IdentityScrubber.knowing(
                List.of("https://" + OWN_SITE + "/cv"), List.of(), List.of()));
        LinkedInQueryPlanService service = new LinkedInQueryPlanService(ai, profiles,
                mock(ProfileSkillRepositoryPort.class), plans, context, new ObjectMapper());

        service.generateForUser(USER_ID);

        ArgumentCaptor<PromptComposition> sent = ArgumentCaptor.forClass(PromptComposition.class);
        verify(ai).generateJson(sent.capture());
        String prompt = sent.getValue().toString();
        assertThat(prompt).contains("Builds payment systems.");
        assertThat(prompt).doesNotContain(LINKEDIN_URL).doesNotContain("linkedin.com")
                .doesNotContain(EMAIL).doesNotContain(OWN_SITE);
    }
}
