package com.esl.util;

import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.regex.Pattern;

public class TtsTextUtil {
    private static final Pattern ENGLISH_OR_DIGIT_PATTERN = Pattern.compile("[A-Za-z0-9]");
    private static final Pattern CJK_CHARS_PATTERN = Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}]+");
    private static final Pattern EMPTY_BRACKETS_PATTERN = Pattern.compile("\\([\\s,.;:!?-]*\\)|\\[[\\s,.;:!?-]*]");
    private static final Pattern SPACE_BEFORE_PUNCT_PATTERN = Pattern.compile("\\s+([,.;:!?])");
    private static final Pattern REPEATED_COMMA_PATTERN = Pattern.compile(",{2,}");
    private static final Pattern COMMA_BEFORE_TERMINAL_PATTERN = Pattern.compile(",+\\s*([.!?])");
    private static final Pattern TERMINAL_BEFORE_COMMA_PATTERN = Pattern.compile("([.!?])\\s*,+");
    private static final Pattern LEADING_PUNCT_PATTERN = Pattern.compile("^[\\s,.;:!?]+");

    private TtsTextUtil() {}

    public static String normalize(String input) {
        if (input == null) {
            return "";
        }
        var text = input.replace("\r\n", "\n").trim();
        text = text.replaceAll("\\s+", " ");
        return text;
    }

    /**
     * Sanitize mixed CJK / fullwidth punctuation text for English-only TTS synthesis and R2 storage keys.
     * Must stay in sync with {@code TtsCloudService.sanitizeForEnglishTts} in {@code esl-ionic}.
     */
    public static String sanitizeForEnglishTts(String input) {
        if (StringUtils.isBlank(input)) {
            return "";
        }

        var text = normalizeFullwidthAndCjkPunctuation(input);
        text = CJK_CHARS_PATTERN.matcher(text).replaceAll(" ");
        text = EMPTY_BRACKETS_PATTERN.matcher(text).replaceAll(" ");
        text = SPACE_BEFORE_PUNCT_PATTERN.matcher(text).replaceAll("$1");
        text = REPEATED_COMMA_PATTERN.matcher(text).replaceAll(",");
        text = COMMA_BEFORE_TERMINAL_PATTERN.matcher(text).replaceAll("$1");
        text = TERMINAL_BEFORE_COMMA_PATTERN.matcher(text).replaceAll("$1");
        text = normalize(text);
        text = LEADING_PUNCT_PATTERN.matcher(text).replaceAll("").trim();
        if (!ENGLISH_OR_DIGIT_PATTERN.matcher(text).find()) {
            return "";
        }
        return text;
    }

    private static String normalizeFullwidthAndCjkPunctuation(String input) {
        var sb = new StringBuilder(input.length());
        for (var i = 0; i < input.length(); i++) {
            var ch = input.charAt(i);
            switch (ch) {
                case '\u00A0', '\u3000' -> sb.append(' ');
                case '\u3001' -> sb.append(", ");
                case '\u3002' -> sb.append(". ");
                case '\u3010' -> sb.append('[');
                case '\u3011' -> sb.append(']');
                default -> {
                    if (ch >= '\u3008' && ch <= '\u300F') {
                        sb.append(' ');
                    } else if (ch >= '\uFF01' && ch <= '\uFF5E') {
                        var ascii = (char) (ch - 0xFEE0);
                        sb.append(ascii);
                        if (isPunctuationNeedingSpace(ascii)) {
                            sb.append(' ');
                        }
                    } else {
                        sb.append(ch);
                    }
                }
            }
        }
        return sb.toString();
    }

    private static boolean isPunctuationNeedingSpace(char ch) {
        return ch == ',' || ch == '.' || ch == '!' || ch == '?' || ch == ';' || ch == ':';
    }

    public static String toPunctuationText(String input) {
        if (StringUtils.isBlank(input)) {
            return input;
        }

        var text = input;
        text = text.replaceAll(",", ", comma,");
        text = text.replaceAll("\\.{3,}|…", ", ellipsis,");
        text = text.replaceAll("\\.", ", full stop,");
        text = text.replaceAll("\\?", ", question mark,");
        text = text.replaceAll("!", ", exclamation mark,");
        text = text.replaceAll(":", ", colon,");
        text = text.replaceAll(";", ", semicolon,");
        text = text.replaceAll("\\(", ", open round bracket,");
        text = text.replaceAll("\\)", ", close round bracket,");
        text = text.replaceAll("\\[", ", open square bracket,");
        text = text.replaceAll("]", ", close square bracket,");
        text = text.replaceAll("/", ", slash,");
        text = text.replaceAll("\"|“|”", ", double quote,");
        text = text.replaceAll("-|—", ", hyphen,");

        text = replaceApostrophes(text);

        var tokens = new ArrayList<String>();
        for (var token : text.split(",")) {
            var cleaned = token.replaceAll("\\s+", " ").trim();
            if (!cleaned.isEmpty()) {
                tokens.add(cleaned);
            }
        }
        return String.join(", ", tokens);
    }

    public static String sha256Hex(String input) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            var hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            var sb = new StringBuilder(hash.length * 2);
            for (var b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available", ex);
        }
    }

    private static String replaceApostrophes(String input) {
        var sb = new StringBuilder();
        for (var i = 0; i < input.length(); i++) {
            var ch = input.charAt(i);
            if (ch == '\'' || ch == '’' || ch == '‘') {
                var prev = i > 0 ? input.charAt(i - 1) : 0;
                var next = i + 1 < input.length() ? input.charAt(i + 1) : 0;
                var prevIsAlphaNum = prev != 0 && Character.isLetterOrDigit(prev);
                var nextIsAlphaNum = next != 0 && Character.isLetterOrDigit(next);
                if (prevIsAlphaNum && nextIsAlphaNum) {
                    sb.append(ch);
                } else {
                    sb.append(", apostrophe,");
                }
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }
}
