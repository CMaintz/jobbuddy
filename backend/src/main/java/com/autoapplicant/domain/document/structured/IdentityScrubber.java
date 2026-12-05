package com.autoapplicant.domain.document.structured;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Removes contact details a user pasted into free text before that text goes to the AI provider.
 * The structured identity fields never travel (see the privacy invariant in CLAUDE.md), but a
 * summary reading "more on linkedin.com/in/me" would carry them anyway.
 *
 * <p>Two layers. {@link #GENERIC} needs no context and removes every URL that has a scheme or
 * starts with {@code www.}, every bare URL on a platform whose path names a person (LinkedIn,
 * GitHub and the like), and every email address. {@link #knowing} adds what only the owner's
 * records can recognise: their own social and website URLs and bare website host, their
 * {@code @handles}, and their own phone number however it is spaced.
 *
 * <p>Deliberately not removed: bare domains in general, because {@code Node.js}, {@code ASP.NET}
 * and an employer called {@code Booking.com} look exactly like one; and phone-shaped numbers in
 * general, because achievements are full of figures. Matches are deleted rather than replaced with
 * a placeholder, which the model would echo into the document, and only the text around a removal
 * is tidied, so the rest of what the user wrote reaches the model as written.
 */
public final class IdentityScrubber {

    /** Context-free: URLs, identity-platform links and email addresses. */
    public static final IdentityScrubber GENERIC = new IdentityScrubber(List.of());

    /**
     * Hosts whose path names a person. A bare link on one of them is removed without knowing the
     * owner, and an owner's URL that is only one of these hosts is not treated as theirs.
     */
    private static final List<String> PERSON_PLATFORM_HOSTS = List.of("linkedin.com", "github.com",
            "gitlab.com", "bitbucket.org", "twitter.com", "x.com", "facebook.com", "instagram.com",
            "medium.com", "stackoverflow.com", "behance.net", "dribbble.com", "kaggle.com",
            "youtube.com", "tiktok.com", "codepen.io", "dev.to", "about.me", "linktr.ee");

    /**
     * Matches start only where a token starts. Besides avoiding matches inside words, this keeps
     * each pattern linear: a long unbroken blob is tried from one position, not every position.
     */
    private static final String TOKEN_START = "(?<![\\w.@/+%-])";

    /** A URL runs to whitespace, and the sentence punctuation after it is not part of it. */
    private static final String URL_REST = "[^\\s<>\"]*[^\\s<>\"'.,;:!?)\\]]";

    /** Bounded, because an unbounded repeated group recurses per repetition and can overflow. */
    private static final String SUBDOMAINS = "(?:[a-z0-9-]+\\.){0,3}";

    private static final Pattern SCHEME_OR_WWW_URL = Pattern.compile(
            "(?i)" + TOKEN_START + "(?:[a-z][a-z0-9+.-]*://|www\\.)" + URL_REST);

    private static final Pattern PERSON_PLATFORM_URL = Pattern.compile("(?i)" + TOKEN_START
            + SUBDOMAINS + "(?:" + String.join("|", PERSON_PLATFORM_HOSTS.stream()
                    .map(Pattern::quote).toList()) + ")/" + URL_REST
            + "|" + TOKEN_START + "[a-z0-9-]+\\.github\\.io\\b(?:/" + URL_REST + ")?");

    private static final Pattern EMAIL = Pattern.compile(
            TOKEN_START + "[A-Za-z0-9._%+-]+@[A-Za-z0-9][A-Za-z0-9.-]*\\.[A-Za-z]{2,}");

    private static final Pattern LEADING_SCHEME = Pattern.compile("(?i)^[a-z][a-z0-9+.-]*://");
    private static final Pattern LEADING_WWW = Pattern.compile("(?i)^www\\.");
    private static final Pattern TRAILING_SLASHES = Pattern.compile("/+$");
    private static final Pattern HANDLE_PREFIX = Pattern.compile("^@+");
    private static final Pattern NON_DIGIT = Pattern.compile("\\D");
    private static final Pattern PHONE_LIST_SEPARATOR = Pattern.compile("[/,;]");

    /**
     * A known URL shorter than this, once scheme and {@code www.} are gone, is too generic to
     * remove wherever it appears.
     */
    private static final int MIN_KNOWN_URL_LENGTH = 5;

    /** A handle is only ever matched with its {@code @}, so a short one is still safe. */
    private static final int MIN_HANDLE_LENGTH = 3;

    /** Fewer digits than this is not a phone number anyone could be reached on. */
    private static final int MIN_PHONE_DIGITS = 6;

    /** Country codes run from one to three digits; the number may be written without one. */
    private static final int MAX_COUNTRY_CODE_DIGITS = 3;

    private static final String PHONE_SEPARATOR = "[\\s().-]*";
    private static final String PHONE_COUNTRY_CODE =
            "(?:(?:\\+|00)\\d{1," + MAX_COUNTRY_CODE_DIGITS + "}" + PHONE_SEPARATOR + ")?";
    /** A national number may carry a trunk 0 ("07911 123456") when written without the code. */
    private static final String TRUNK_PREFIX = "0?" + PHONE_SEPARATOR;

    /** Marks where something was removed, so tidying touches only those spots. */
    private static final String REMOVED = "";
    private static final Pattern REMOVED_RUN = Pattern.compile(REMOVED + "(?:[ \\t]*" + REMOVED + ")+");
    private static final Pattern REMOVED_IN_BRACKETS =
            Pattern.compile("[(\\[<][ \\t]*" + REMOVED + "[ \\t]*[)\\]>]");
    private static final Pattern REMOVED_AT_EDGE =
            Pattern.compile("(?m)^[ \\t]*" + REMOVED + "[ \\t]*|[ \\t]*" + REMOVED + "[ \\t]*$");
    private static final Pattern REMOVED_BEFORE_PUNCTUATION =
            Pattern.compile("[ \\t]*" + REMOVED + "[ \\t]*(?=[.,;:!?)\\]])");
    private static final Pattern REMOVED_BETWEEN_WORDS = Pattern.compile("[ \\t]*" + REMOVED + "[ \\t]*");

    private final List<Pattern> ownerPatterns;

    private IdentityScrubber(List<Pattern> ownerPatterns) {
        this.ownerPatterns = ownerPatterns;
    }

    /**
     * A scrubber that also removes this owner's own URLs, handles and phone numbers. Null, blank
     * and too-short values are ignored, as is a URL that is only a shared platform's host.
     */
    public static IdentityScrubber knowing(Collection<String> ownUrls, Collection<String> ownHandles,
                                           Collection<String> ownPhones) {
        List<Pattern> patterns = new ArrayList<>();
        ownUrls.stream().filter(Objects::nonNull).forEach(url -> patterns.addAll(ownUrlPatterns(url)));
        ownHandles.stream().map(IdentityScrubber::ownHandlePattern).filter(Objects::nonNull)
                .forEach(patterns::add);
        ownPhones.stream().filter(Objects::nonNull)
                .flatMap(PHONE_LIST_SEPARATOR::splitAsStream)
                .forEach(phone -> patterns.addAll(ownPhonePatterns(phone)));
        return new IdentityScrubber(List.copyOf(patterns));
    }

    /** {@code text} without the contact details this scrubber knows; null stays null. */
    public String scrub(String text) {
        if (text == null) return null;
        String result = text;
        for (Pattern owner : ownerPatterns) result = owner.matcher(result).replaceAll(REMOVED);
        result = SCHEME_OR_WWW_URL.matcher(result).replaceAll(REMOVED);
        result = PERSON_PLATFORM_URL.matcher(result).replaceAll(REMOVED);
        result = EMAIL.matcher(result).replaceAll(REMOVED);
        return result.contains(REMOVED) ? closeGaps(result) : text;
    }

    /** Every entry of {@code texts} scrubbed; a null list stays null. */
    public List<String> scrub(List<String> texts) {
        return texts == null ? null : texts.stream().map(this::scrub).toList();
    }

    /** Closes the gap each removal left, so "see (https://x.dk)." becomes "see." not "see ()." */
    private static String closeGaps(String text) {
        String result = REMOVED_RUN.matcher(text).replaceAll(REMOVED);
        result = REMOVED_IN_BRACKETS.matcher(result).replaceAll(REMOVED);
        result = REMOVED_AT_EDGE.matcher(result).replaceAll("");
        result = REMOVED_BEFORE_PUNCTUATION.matcher(result).replaceAll("");
        return REMOVED_BETWEEN_WORDS.matcher(result).replaceAll(" ");
    }

    /** The full URL in any form, plus its bare host when that host is the owner's own. */
    private static List<Pattern> ownUrlPatterns(String url) {
        String core = addressCore(url);
        String host = core.split("/", 2)[0];
        if (core.length() < MIN_KNOWN_URL_LENGTH || !host.contains(".")) return List.of();
        if (PERSON_PLATFORM_HOSTS.contains(host)) {
            return host.equals(core) ? List.of() : List.of(ownAddressPattern(core));
        }
        return host.equals(core) ? List.of(ownAddressPattern(core))
                : List.of(ownAddressPattern(core), ownAddressPattern(host));
    }

    /** The URL as people write it in prose: lower case, no scheme, no www., no trailing slash. */
    private static String addressCore(String url) {
        String withoutScheme = LEADING_SCHEME.matcher(url.strip()).replaceFirst("");
        String withoutWww = LEADING_WWW.matcher(withoutScheme).replaceFirst("");
        return TRAILING_SLASHES.matcher(withoutWww).replaceFirst("").toLowerCase(Locale.ROOT);
    }

    /** {@code core} with any scheme or subdomain in front and any path after it. */
    private static Pattern ownAddressPattern(String core) {
        return Pattern.compile("(?i)" + TOKEN_START + "(?:[a-z][a-z0-9+.-]*://)?" + SUBDOMAINS
                + Pattern.quote(core) + "(?![\\w-])(?:/" + URL_REST + ")?/?");
    }

    /** "@handle", never the bare word: a handle can be an ordinary word too. */
    private static Pattern ownHandlePattern(String handle) {
        if (handle == null) return null;
        String bare = HANDLE_PREFIX.matcher(handle.strip()).replaceFirst("");
        if (bare.length() < MIN_HANDLE_LENGTH) return null;
        return Pattern.compile("(?i)(?<![\\w@])@" + Pattern.quote(bare) + "(?![\\w-])");
    }

    /** The stored number in any spacing, plus its national forms when it carries a country code. */
    private static List<Pattern> ownPhonePatterns(String phone) {
        String digits = NON_DIGIT.matcher(phone).replaceAll("");
        if (digits.length() < MIN_PHONE_DIGITS) return List.of();
        List<Pattern> patterns = new ArrayList<>(nationalPhonePatterns(phone.strip(), digits));
        patterns.add(phonePattern("(?:\\+|00)?", digits));
        return patterns;
    }

    /**
     * The number written without its country code, optionally with a trunk 0; none when it was
     * stored without a code. The code's length is unknown, so every length a code can have is
     * tried.
     */
    private static List<Pattern> nationalPhonePatterns(String stored, String digits) {
        String internationalDigits = stored.startsWith("00") ? digits.substring(2)
                : stored.startsWith("+") ? digits : "";
        List<Pattern> patterns = new ArrayList<>();
        for (int code = 1; code <= MAX_COUNTRY_CODE_DIGITS; code++) {
            String national = internationalDigits.substring(Math.min(code, internationalDigits.length()));
            if (national.length() >= MIN_PHONE_DIGITS) {
                patterns.add(phonePattern(PHONE_COUNTRY_CODE + TRUNK_PREFIX, national));
            }
        }
        return patterns;
    }

    /** {@code prefix}, then the digits with any spacing between them, not inside a longer number. */
    private static Pattern phonePattern(String prefix, String digits) {
        String spaced = String.join(PHONE_SEPARATOR, digits.split(""));
        return Pattern.compile("(?<![\\d+])" + prefix + spaced + "(?!\\d)");
    }
}
