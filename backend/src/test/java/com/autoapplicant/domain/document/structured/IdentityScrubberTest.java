package com.autoapplicant.domain.document.structured;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class IdentityScrubberTest {

    private static final IdentityScrubber GENERIC = IdentityScrubber.GENERIC;
    private static final IdentityScrubber FREJA = IdentityScrubber.knowing(
            List.of("https://www.linkedin.com/in/freja-testesen/", "https://freja.example.dk/cv"),
            List.of("@frejadev"), List.of("+45 12 34 56 78"));

    @Test
    void removesUrlsWithASchemeOrWww() {
        assertThat(GENERIC.scrub("Portfolio: https://freja.example.dk/work, and www.freja.dk."))
                .isEqualTo("Portfolio:, and.");
    }

    @Test
    void removesBareLinksOnPlatformsWhosePathNamesAPerson() {
        assertThat(GENERIC.scrub("See linkedin.com/in/freja-testesen and github.com/freja."))
                .isEqualTo("See and.");
        assertThat(GENERIC.scrub("Blog at freja.github.io.")).isEqualTo("Blog at.");
    }

    @Test
    void removesEmailAddresses() {
        assertThat(GENERIC.scrub("Reference: Jens (jens.hansen@firma.dk)."))
                .isEqualTo("Reference: Jens.");
    }

    @Test
    void leavesTechnologyNamesEmployersAndFiguresAlone() {
        String text = "Moved Node.js and ASP.NET services at Booking.com; builds went from 40"
                + " minutes to 9, +30% throughput, 2019 - 2021, CI/CD.";

        assertThat(GENERIC.scrub(text)).isSameAs(text);
        assertThat(FREJA.scrub(text)).isSameAs(text);
    }

    @Test
    void tidiesOnlyWhereSomethingWasRemoved() {
        assertThat(GENERIC.scrub("Wrote render() hooks in C# and .NET, demo at www.demo.dk"))
                .isEqualTo("Wrote render() hooks in C# and .NET, demo at");
        assertThat(GENERIC.scrub("Skills:\n  - Java\n    - Spring  !\nhttps://x.dk"))
                .isEqualTo("Skills:\n  - Java\n    - Spring  !\n");
    }

    @Test
    void aLongUnbrokenBlobIsScrubbedQuicklyAndWithoutOverflowing() {
        String blob = "ab.".repeat(20_000) + " " + "a".repeat(50_000) + "@";

        String scrubbed = assertTimeoutPreemptively(Duration.ofSeconds(2), () -> GENERIC.scrub(blob));

        assertThat(scrubbed).isEqualTo(blob);
    }

    @Test
    void removesTheOwnersWebsiteAndItsBareHostWrittenWithoutAScheme() {
        assertThat(GENERIC.scrub("More at freja.example.dk/cv")).isEqualTo("More at freja.example.dk/cv");
        assertThat(FREJA.scrub("More at freja.example.dk/cv")).isEqualTo("More at");
        assertThat(FREJA.scrub("See freja.example.dk and blog.freja.example.dk."))
                .isEqualTo("See and.");
    }

    @Test
    void doesNotRemoveALongerDomainThatMerelyEndsLikeTheOwners() {
        String text = "Worked on notfreja.example.dk and freja.example.dkx.";

        assertThat(FREJA.scrub(text)).isEqualTo(text);
    }

    @Test
    void aStoredPlatformUrlDoesNotMakeThePlatformItselfTheOwners() {
        IdentityScrubber scrubber = IdentityScrubber.knowing(
                List.of("https://github.com/", "https://www.linkedin.com/in/freja"), List.of(),
                List.of());
        String text = "Mirrored repos from GitHub.com and LinkedIn.com data.";

        assertThat(scrubber.scrub(text)).isEqualTo(text);
    }

    @Test
    void removesTheOwnersHandleOnlyWithItsAt() {
        assertThat(FREJA.scrub("Tweets as @frejadev, the frejadev tool."))
                .isEqualTo("Tweets as, the frejadev tool.");
    }

    @Test
    void removesTheOwnersPhoneHoweverItIsSpaced() {
        assertThat(FREJA.scrub("Call +45 12 34 56 78.")).isEqualTo("Call.");
        assertThat(FREJA.scrub("Call 0045-12345678.")).isEqualTo("Call.");
        assertThat(FREJA.scrub("Call 12 34 56 78 or 1234 5678.")).isEqualTo("Call or.");
    }

    @Test
    void findsAForeignPhoneWrittenNationallyAndEachOfSeveralStoredNumbers() {
        IdentityScrubber scrubber = IdentityScrubber.knowing(List.of(), List.of(),
                List.of("+44 7911 123456", "+1 (555) 123-4567 / 87654321"));

        assertThat(scrubber.scrub("UK 07911 123456, US (555) 123-4567, DK 87 65 43 21."))
                .isEqualTo("UK, US, DK.");
    }

    @Test
    void leavesOtherNumbersThatShareTheOwnersDigits() {
        String text = "Served 912345678 requests and 1234567 users.";

        assertThat(FREJA.scrub(text)).isEqualTo(text);
    }

    @Test
    void ignoresKnownValuesTooShortToMatchSafely() {
        IdentityScrubber scrubber = IdentityScrubber.knowing(
                Arrays.asList(null, " ", "a.io", "localhost"), Arrays.asList(null, "@x"),
                Arrays.asList(null, "112"));
        String text = "Called 112 from a.io on localhost, @x.";

        assertThat(scrubber.scrub(text)).isEqualTo(text);
    }
}
