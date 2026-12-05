package com.autoapplicant.usecase.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.autoapplicant.domain.ai.AiCompletion;
import com.autoapplicant.domain.document.PromptComposition;
import com.autoapplicant.domain.document.design.CvLayoutRejectedException;
import com.autoapplicant.port.out.ai.ChatProviderPort;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The model's reply becomes a layout the renderer draws and she may save, so nothing outside the
 * spec vocabulary may come back from here, and a palette she did not ask for must not override
 * her theme colour.
 */
class CvLayoutBuilderServiceTest {

    private static final String VALID = """
            {"columns":2,"side":{"width":30,"position":"left","fill":"solid"},
             "sections":{"main":["summary","experience"],"side":["skills","languages"]}}""";

    /** Three columns: outside the vocabulary. */
    private static final String INVALID = "{\"columns\":3}";

    /**
     * Bug caught: an invalid reply is returned as a spec (no validation), or the service gives up
     * without the one retry, or retries without telling the model what was wrong.
     */
    @Test
    void retriesAnInvalidReplyOnceWithTheValidationError() {
        ScriptedReplies model = new ScriptedReplies(INVALID, VALID);

        Map<String, Object> spec = new CvLayoutBuilderService(model).build("sidebar on the left", null).join();

        assertThat(spec).containsEntry("columns", 2);
        assertThat(model.prompts).hasSize(2);
        assertThat(model.prompts.get(1).userPromptTemplate())
                .contains("layout.columns must be 1 or 2")
                .contains(INVALID);
    }

    /** Bug caught: a second invalid reply is returned, retried forever, or leaks as a 400. */
    @Test
    void reportsAReplyThatIsStillInvalidAfterTheRetry() {
        ScriptedReplies model = new ScriptedReplies(INVALID, "not json at all");

        assertThatThrownBy(() -> new CvLayoutBuilderService(model).build("sidebar on the left", null).join())
                .isInstanceOf(CompletionException.class)
                .cause()
                .isInstanceOfSatisfying(CvLayoutRejectedException.class,
                        e -> assertThat(e.reason()).isEqualTo(CvLayoutRejectedException.Reason.INVALID));
        assertThat(model.prompts).hasSize(2);
    }

    /** Bug caught: a refine turn builds from scratch, so "narrower sidebar" loses everything else. */
    @Test
    void aRefineTurnSendsTheCurrentSpec() {
        ScriptedReplies model = new ScriptedReplies(VALID);
        Map<String, Object> current = Map.of("columns", 2, "header", Map.of("style", "band"));

        new CvLayoutBuilderService(model).build("narrower sidebar", current).join();

        assertThat(model.prompts.get(0).userPromptTemplate())
                .contains("\"header\":{\"style\":\"band\"}")
                .contains("narrower sidebar");
    }

    /**
     * Bug caught: a model that answers a refine turn with only the keys it changed resets every
     * other choice she made to its default.
     */
    @Test
    void aPartialRefineReplyKeepsTheRestOfTheCurrentLayout() {
        ScriptedReplies model = new ScriptedReplies("{\"side\":{\"width\":28}}");
        Map<String, Object> current = Map.of("columns", 2, "header", Map.of("style", "band"),
                "side", Map.of("width", 35, "position", "right"));

        Map<String, Object> spec = new CvLayoutBuilderService(model).build("narrower sidebar", current).join();

        assertThat(spec).containsEntry("header", Map.of("style", "band"))
                .containsEntry("side", Map.of("width", 28, "position", "right"));
    }

    /**
     * Bug caught: section lists are merged key by key, so going to one column keeps her old side
     * list and the layout is refused as a one-column layout with side sections.
     */
    @Test
    void aRefineReplyReplacesTheSectionPlacementWhole() {
        ScriptedReplies model = new ScriptedReplies(
                "{\"columns\":1,\"sections\":{\"main\":[\"summary\",\"experience\",\"skills\"]}}");
        Map<String, Object> current = Map.of("columns", 2,
                "sections", Map.of("main", List.of("summary", "experience"), "side", List.of("skills")));

        Map<String, Object> spec = new CvLayoutBuilderService(model).build("one column", current).join();

        assertThat(spec).containsEntry("sections", Map.of("main", List.of("summary", "experience", "skills")));
    }

    /** Bug caught: an invalid current spec is sent to the model instead of being refused. */
    @Test
    void refusesAnInvalidCurrentSpecWithoutCallingTheModel() {
        ScriptedReplies model = new ScriptedReplies(VALID);

        assertThatThrownBy(() -> new CvLayoutBuilderService(model)
                .build("narrower sidebar", Map.of("columns", 5)).join())
                .cause()
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(model.prompts).isEmpty();
    }

    /**
     * Bug caught: a palette she never asked for is kept, and its accent then overrides her theme
     * colour so every colour style request does nothing. The last three use words that look like
     * colours but are about something else.
     */
    @ParameterizedTest
    @ValueSource(strings = {"one column, plain header", "sort the sections by relevance",
            "more white space between sections", "no accent on headings, just bold"})
    void stripsAPaletteSheDidNotAskFor(String request) {
        String reply = "{\"columns\":1,\"palette\":{\"accent\":\"#0f766e\"}}";

        Map<String, Object> spec = new CvLayoutBuilderService(new ScriptedReplies(reply)).build(request, null).join();

        assertThat(spec).containsEntry("columns", 1).doesNotContainKey("palette");
    }

    /** Bug caught: the palette is stripped always, so asking for colours does nothing. */
    @ParameterizedTest
    @ValueSource(strings = {"one column with a teal accent", "én kolonne med grønne farver",
            "brug mørkeblå overskrifter", "headings in #1d4ed8"})
    void keepsThePaletteWhenSheAsksForColours(String request) {
        String reply = "{\"columns\":1,\"palette\":{\"accent\":\"#0f766e\"}}";

        Map<String, Object> spec = new CvLayoutBuilderService(new ScriptedReplies(reply)).build(request, null).join();

        assertThat(spec).containsEntry("palette", Map.of("accent", "#0f766e"));
    }

    /**
     * Bug caught: a later turn drops (or rewrites) the colours she asked for in an earlier one,
     * either because the turn is not about colour or because the reply simply left palette out.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            narrower sidebar           | {"columns":2,"side":{"width":26},"palette":{"accent":"#ff0000"}}
            narrower sidebar           | {"columns":2,"side":{"width":26}}
            a red line between columns | {"columns":2,"dividers":{"columns":true}}
            """)
    void keepsTheCurrentPaletteUnlessTheReplyChangesItForAColourRequest(String request, String reply) {
        Map<String, Object> current = Map.of("columns", 2, "palette", Map.of("accent", "#0f766e"));

        Map<String, Object> spec = new CvLayoutBuilderService(new ScriptedReplies(reply)).build(request, current).join();

        assertThat(spec).containsEntry("palette", Map.of("accent", "#0f766e"));
    }

    /**
     * Bug caught: "{}" (the prompt's "cannot do that") on a turn with colours carried over comes
     * back as a spec holding only her palette, which resets every other choice to its default.
     */
    @Test
    void anEmptyReplyIsReportedAsEmptyEvenWithAPaletteToCarryOver() {
        Map<String, Object> current = Map.of("columns", 1, "header", Map.of("style", "band"),
                "palette", Map.of("accent", "#0f766e"));

        assertThatThrownBy(() -> new CvLayoutBuilderService(new ScriptedReplies("{}"))
                .build("make it look like a rocket", current).join())
                .cause()
                .isInstanceOfSatisfying(CvLayoutRejectedException.class,
                        e -> assertThat(e.reason()).isEqualTo(CvLayoutRejectedException.Reason.EMPTY));
    }

    /** Bug caught: a reply that changes nothing is previewed as a new layout identical to hers. */
    @Test
    void aReplyThatChangesNothingIsReportedAsEmpty() {
        Map<String, Object> current = Map.of("columns", 1);

        assertThatThrownBy(() -> new CvLayoutBuilderService(new ScriptedReplies("{\"columns\":1}"))
                .build("make it look like a rocket", current).join())
                .cause()
                .isInstanceOfSatisfying(CvLayoutRejectedException.class,
                        e -> assertThat(e.reason()).isEqualTo(CvLayoutRejectedException.Reason.EMPTY));
    }

    /** Returns the scripted replies in order and keeps every prompt it was sent. */
    private static final class ScriptedReplies implements ChatProviderPort {

        private final Deque<String> replies;
        final List<PromptComposition> prompts = new ArrayList<>();

        ScriptedReplies(String... replies) {
            this.replies = new ArrayDeque<>(List.of(replies));
        }

        @Override
        public AiCompletion complete(PromptComposition composition, boolean jsonObject, String operation) {
            prompts.add(composition);
            return AiCompletion.untracked(replies.removeFirst(), "test-model");
        }

        @Override
        public String chatModelName() {
            return "test-model";
        }
    }
}
