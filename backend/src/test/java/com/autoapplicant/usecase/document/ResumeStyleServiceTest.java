package com.autoapplicant.usecase.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.autoapplicant.domain.ai.AiCompletion;
import com.autoapplicant.domain.document.PromptComposition;
import com.autoapplicant.domain.document.design.ResumeDesign;
import com.autoapplicant.domain.document.design.ResumeStyle;
import com.autoapplicant.domain.document.design.ResumeStyleRejectedException;
import com.autoapplicant.port.out.ai.ChatProviderPort;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The model's reply is the only thing between her words and her saved design, so anything it
 * returns beyond the builder's own controls must be refused rather than previewed.
 */
class ResumeStyleServiceTest {

    private static final ResumeStyle CURRENT = new ResumeStyle(
            new ResumeDesign.Theme("#18324a", "#1f2937", "Inter", 1.0, 1.5, 20.0),
            Map.of(),
            List.of("summary", "experience", "education"),
            List.of("skills", "languages"),
            List.of());

    /**
     * Bug caught: the reply is parsed leniently or only partly checked, so a key the builder has
     * no control for, a value outside a control's range, or a font that does not print reaches
     * the preview and then her saved draft.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            unknown top-level key             | {"theme":{"color":"#112233"},"layout":"modern"}
            unknown theme key                 | {"theme":{"colour":"#112233"}}
            unknown section style key         | {"sectionStyles":{"experience":{"underline":true}}}
            line spacing above the control    | {"theme":{"lineSpacing":3.0}}
            section spacing below the control | {"theme":{"sectionSpacing":2}}
            text size between the levels      | {"theme":{"scale":0.92}}
            font the picker does not offer    | {"theme":{"font":"Comic Sans MS"}}
            font kept only for old drafts     | {"theme":{"font":"Helvetica"}}
            colour that is not hex            | {"theme":{"color":"red"}}
            section size above the control    | {"sectionStyles":{"experience":{"scale":2.0}}}
            style for a section the CV lacks  | {"sectionStyles":{"photo":{"bold":true}}}
            order that drops a section        | {"mainOrder":["summary","experience"]}
            order that repeats a section      | {"mainOrder":["summary","experience","education","skills"]}
            hiding a section the CV lacks     | {"hidden":["hobbies"]}
            a second object after the first   | {"theme":{"font":"Lora"}} {"layout":"modern"}
            """)
    void rejectsAReplyOutsideTheBuildersSettings(String why, String reply) {
        assertThatThrownBy(() -> service(reply).propose("tighter please", CURRENT).join())
                .isInstanceOf(CompletionException.class)
                .cause()
                .isInstanceOfSatisfying(ResumeStyleRejectedException.class,
                        e -> assertThat(e.reason()).isEqualTo(ResumeStyleRejectedException.Reason.INVALID));
    }

    /**
     * Bug caught: a reply that changes nothing (empty, an empty section style, or the current
     * values echoed back) is previewed as a proposal identical to her CV.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            empty object          | {}
            empty section style   | {"sectionStyles":{"experience":{}}}
            current values echoed | {"theme":{"lineSpacing":1.5},"hidden":[]}
            """)
    void aReplyThatChangesNothingMeansTheSettingsCannotDoIt(String why, String reply) {
        assertThatThrownBy(() -> service(reply).propose("make the headings smaller", CURRENT).join())
                .cause()
                .isInstanceOfSatisfying(ResumeStyleRejectedException.class,
                        e -> assertThat(e.reason()).isEqualTo(ResumeStyleRejectedException.Reason.EMPTY));
    }

    /** Bug caught: the checks reject every reply, or drop the parts they did not look at. */
    @Test
    void returnsAReplyInsideTheSettings() {
        String reply = """
                ```json
                {"theme":{"color":"#334455","scale":0.85,"lineSpacing":1.3,"sectionSpacing":12},
                 "sectionStyles":{"experience":{"bold":true,"scale":0.9}},
                 "mainOrder":["experience","summary","education"],
                 "hidden":["languages"]}
                ```""";

        ResumeStyle patch = service(reply).propose("tighter, experience first", CURRENT).join();

        assertThat(patch.theme()).isEqualTo(new ResumeDesign.Theme("#334455", null, null, 0.85, 1.3, 12.0));
        assertThat(patch.sectionStyles())
                .containsExactly(Map.entry("experience", new ResumeDesign.SectionStyle(null, true, null, null, 0.9)));
        assertThat(patch.mainOrder()).containsExactly("experience", "summary", "education");
        assertThat(patch.sideOrder()).isNull();
        assertThat(patch.hidden()).containsExactly("languages");
    }

    /** Bug caught: only column sections may be styled, so the header the builder styles is refused. */
    @Test
    void stylesTheHeaderThoughNoColumnListsIt() {
        ResumeStyle patch = service("{\"sectionStyles\":{\"header\":{\"font\":\"Lora\"}}}")
                .propose("name in Lora", CURRENT).join();

        assertThat(patch.sectionStyles()).containsKey("header");
    }

    /**
     * Bug caught: null entries in her current settings reach the prompt as {@code "header":null},
     * which the model is told to repeat back into its patch.
     */
    @Test
    void leavesNullSettingsOutOfThePrompt() {
        Map<String, ResumeDesign.SectionStyle> styles = new HashMap<>();
        styles.put("header", null);
        ResumeStyle current = new ResumeStyle(CURRENT.theme(), styles, CURRENT.mainOrder(),
                CURRENT.sideOrder(), CURRENT.hidden());
        List<String> prompts = new ArrayList<>();
        ChatProviderPort recording = new ChatProviderPort() {
            @Override
            public AiCompletion complete(PromptComposition composition, boolean jsonObject, String operation) {
                prompts.add(composition.resolvedFinalPrompt());
                return AiCompletion.untracked("{\"theme\":{\"color\":\"#334455\"}}", "test-model");
            }

            @Override
            public String chatModelName() {
                return "test-model";
            }
        };

        new ResumeStyleService(recording).propose("darker", current).join();

        assertThat(prompts).singleElement().asString().doesNotContain("null");
    }

    private static ResumeStyleService service(String reply) {
        return new ResumeStyleService(new FixedReply(reply));
    }

    private record FixedReply(String reply) implements ChatProviderPort {

        @Override
        public AiCompletion complete(PromptComposition composition, boolean jsonObject, String operation) {
            return AiCompletion.untracked(reply, "test-model");
        }

        @Override
        public String chatModelName() {
            return "test-model";
        }
    }
}
