package io.github.sanathupadhya.chat;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Masks swear words in chat with asterisks ("what the ****"). Case doesn't matter, and nor do
 * dots, dashes or spaces between the letters ("f.u.c.k"). A word ending in {@code *} also catches
 * longer words that start with it ("fucking"); the others only match whole words, so "class" or
 * "Dickens" pass. A small list on purpose: it keeps the table friendly, it isn't a moderator.
 */
public final class ChatFilter {

    private static final List<String> WORDS = List.of(
            "fuck*", "motherfuck*", "shit*", "bullshit*", "cunt*", "bitch*", "asshole*", "bastard*",
            "dick", "dicks", "dickhead*", "cock", "cocks", "cocksucker*", "pussy", "pussies", "slut*",
            "whore*", "fag", "fags", "faggot*", "nigger*", "nigga*", "retard", "retards", "retarded",
            "wanker*", "twat*", "prick", "pricks");

    private static final Pattern PATTERN = Pattern.compile(WORDS.stream()
            .map(ChatFilter::wordPattern)
            .collect(Collectors.joining("|", "(?<![\\p{L}\\p{N}])(?:", ")")),
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private ChatFilter() {
    }

    /** The text with every swear word's letters replaced by {@code *}. */
    public static String mask(String text) {
        Matcher m = PATTERN.matcher(text);
        if (!m.find()) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        do {
            m.appendReplacement(out, Matcher.quoteReplacement(m.group().replaceAll("[\\p{L}\\p{N}]", "*")));
        } while (m.find());
        m.appendTail(out);
        return out.toString();
    }

    private static String wordPattern(String word) {
        boolean stem = word.endsWith("*");
        String letters = stem ? word.substring(0, word.length() - 1) : word;
        String spaced = letters.chars()
                .mapToObj(c -> Pattern.quote(String.valueOf((char) c)) + "+")
                .collect(Collectors.joining("[\\s._\\-*]*"));
        return stem ? spaced + "[\\p{L}]*" : spaced + "(?![\\p{L}\\p{N}])";
    }
}
