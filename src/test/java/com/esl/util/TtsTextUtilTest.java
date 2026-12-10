package com.esl.util;

import com.esl.service.tts.TtsAudioKeyBuilder;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class TtsTextUtilTest {

    @Test
    void normalizeShouldTrimAndCollapseWhitespace() {
        var input = "  Hello \r\n  world\t\t\n";
        var result = TtsTextUtil.normalize(input);
        assertEquals("Hello world", result);
    }

    @Test
    void normalizeShouldReturnEmptyStringForNull() {
        var result = TtsTextUtil.normalize(null);
        assertEquals("", result);
    }

    @Test
    void punctuationTextShouldReplacePunctuationWhenEnabled() {
        var input = "Hi, world!";
        var result = TtsTextUtil.toPunctuationText(input);
        assertEquals("Hi, comma, world, exclamation mark", result);
    }


    @Test
    void punctuationTextShouldReplaceHyphenWhenEnabled() {
        var input = "alpha-beta";
        var result = TtsTextUtil.toPunctuationText(input);
        assertEquals("alpha, hyphen, beta", result);
    }

    @Test
    void punctuationTextShouldPreserveInternalApostrophes() {
        var input = "don't";
        var result = TtsTextUtil.toPunctuationText(input);
        assertEquals("don't", result);
    }

    @Test
    void punctuationTextShouldSpeakStandaloneApostrophes() {
        var input = "'Hello'";
        var result = TtsTextUtil.toPunctuationText(input);
        assertEquals("apostrophe, Hello, apostrophe", result);
    }

    @Test
    void sha256HexShouldBeDeterministic() {
        var input = "hello";
        var first = TtsTextUtil.sha256Hex(input);
        var second = TtsTextUtil.sha256Hex(input);
        assertEquals(first, second);
    }

    @Test
    void sanitizeForEnglishTtsShouldHandleMixedCjkAndFullwidthPunctuation() {
        assertEquals("memory", TtsTextUtil.sanitizeForEnglishTts("记忆，回忆memory"));
        assertEquals("wish", TtsTextUtil.sanitizeForEnglishTts("祝愿，愿望wish"));
        assertEquals("hobby", TtsTextUtil.sanitizeForEnglishTts("兴趣、爱好hobby"));
        assertEquals("sweep the tomb", TtsTextUtil.sanitizeForEnglishTts("扫墓sweep the tomb"));
    }

    @Test
    void sanitizeForEnglishTtsShouldNormalizeFullwidthPunctuationAndBrackets() {
        assertEquals("Hello, world!", TtsTextUtil.sanitizeForEnglishTts("Hello，world！"));
        assertEquals("memory", TtsTextUtil.sanitizeForEnglishTts("memory（记忆）"));
        assertEquals("memory", TtsTextUtil.sanitizeForEnglishTts("memory（记忆，回忆）"));
        assertEquals("apple banana", TtsTextUtil.sanitizeForEnglishTts("apple（苹果）banana"));
        assertEquals("memory", TtsTextUtil.sanitizeForEnglishTts("【记忆】memory"));
        assertEquals("Hello.", TtsTextUtil.sanitizeForEnglishTts("你好。Hello，世界。"));
        assertEquals("hello", TtsTextUtil.sanitizeForEnglishTts("ｈｅｌｌｏ"));
    }

    @Test
    void sanitizeForEnglishTtsShouldPreserveNormalEnglishText() {
        assertEquals("Hello, world.", TtsTextUtil.sanitizeForEnglishTts("Hello, world."));
        assertEquals("Wait... really?", TtsTextUtil.sanitizeForEnglishTts("Wait... really?"));
        assertEquals("don't", TtsTextUtil.sanitizeForEnglishTts("don't"));
        assertEquals("1,000", TtsTextUtil.sanitizeForEnglishTts("1,000"));
        assertEquals("123", TtsTextUtil.sanitizeForEnglishTts("123"));
        assertEquals("sweep the tomb", TtsTextUtil.sanitizeForEnglishTts("sweep\u00A0the tomb"));
        assertEquals("Hello, world", TtsTextUtil.sanitizeForEnglishTts("Hello，记忆，world"));
    }

    @Test
    void sanitizeForEnglishTtsShouldReturnEmptyWhenNoPronounceableEnglishRemains() {
        assertEquals("", TtsTextUtil.sanitizeForEnglishTts("记忆，回忆"));
        assertEquals("", TtsTextUtil.sanitizeForEnglishTts("，。！？；：（）【】、"));
        assertEquals("", TtsTextUtil.sanitizeForEnglishTts("..."));
        assertEquals("", TtsTextUtil.sanitizeForEnglishTts("!!!---"));
        assertEquals("", TtsTextUtil.sanitizeForEnglishTts("   "));
        assertEquals("", TtsTextUtil.sanitizeForEnglishTts(""));
        assertEquals("", TtsTextUtil.sanitizeForEnglishTts(null));
    }

    @Test
    void sanitizedAudioKeysShouldMatchCleanEnglishGoldenKeys() {
        var cases = List.of(
                List.of("记忆，回忆memory", "memory"),
                List.of("祝愿，愿望wish", "wish"),
                List.of("兴趣、爱好hobby", "hobby"),
                List.of("扫墓sweep the tomb", "sweep the tomb"),
                List.of("sweep\u00A0the tomb", "sweep the tomb"),
                List.of("Hello，world！", "Hello, world!"),
                List.of("Hello，记忆，world", "Hello, world"),
                List.of("memory（记忆）", "memory"),
                List.of("apple（苹果）banana", "apple banana"),
                List.of("你好。Hello，世界。", "Hello."),
                List.of("ｈｅｌｌｏ", "hello")
        );

        for (var pair : cases) {
            var sanitized = TtsTextUtil.sanitizeForEnglishTts(pair.get(0));
            var clean = pair.get(1);
            var actualKey = TtsAudioKeyBuilder.buildAudioKey("v2", sanitized, TtsTextUtil.sha256Hex(sanitized));
            var expectedKey = TtsAudioKeyBuilder.buildAudioKey("v2", clean, TtsTextUtil.sha256Hex(clean));
            assertEquals(expectedKey, actualKey);
        }

        var fullwidthHello = TtsTextUtil.sanitizeForEnglishTts("ｈｅｌｌｏ");
        assertEquals(
                "tts/v2/he/hello/2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824.mp3",
                TtsAudioKeyBuilder.buildAudioKey("v2", fullwidthHello, TtsTextUtil.sha256Hex(fullwidthHello))
        );

        var punctSanitized = TtsTextUtil.normalize(TtsTextUtil.toPunctuationText(TtsTextUtil.sanitizeForEnglishTts("Hello，world！")));
        var punctClean = TtsTextUtil.normalize(TtsTextUtil.toPunctuationText("Hello, world!"));
        assertEquals("Hello, comma, world, exclamation mark", punctSanitized);
        assertEquals(
                TtsAudioKeyBuilder.buildAudioKey("v2", punctClean, TtsTextUtil.sha256Hex(punctClean)),
                TtsAudioKeyBuilder.buildAudioKey("v2", punctSanitized, TtsTextUtil.sha256Hex(punctSanitized))
        );
    }

}
