package com.esl.util;

import com.esl.entity.dictation.Dictation;
import org.apache.commons.codec.digest.DigestUtils;

import java.util.Locale;
import java.util.regex.Pattern;

public final class DictationQuestionKeyNormalizer {
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private DictationQuestionKeyNormalizer() {}

    public static String normalize(Dictation.DictationType type, String raw) {
        if (raw == null) {
            return "";
        }
        var collapsed = WHITESPACE.matcher(raw.trim()).replaceAll(" ");
        if (type == Dictation.DictationType.Vocab) {
            return collapsed.toLowerCase(Locale.ROOT);
        }
        return collapsed;
    }

    public static String sha256Hex(String normalizedKey) {
        return DigestUtils.sha256Hex(normalizedKey == null ? "" : normalizedKey);
    }

    public static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
