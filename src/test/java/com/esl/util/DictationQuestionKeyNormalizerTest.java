package com.esl.util;

import com.esl.entity.dictation.Dictation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class DictationQuestionKeyNormalizerTest {

    @Test
    void normalizeVocab_trimsLowercasesAndCollapsesWhitespace() {
        assertEquals("ice cream", DictationQuestionKeyNormalizer.normalize(Dictation.DictationType.Vocab, "  Ice   Cream \t "));
        assertEquals("", DictationQuestionKeyNormalizer.normalize(Dictation.DictationType.Vocab, null));
    }

    @Test
    void normalizeArticle_trimsAndCollapsesWhitespacePreservingCase() {
        assertEquals("It is a Test.", DictationQuestionKeyNormalizer.normalize(Dictation.DictationType.Article, "  It   is  a\nTest. "));
    }

    @Test
    void sha256Hex_isDeterministicAnd64Chars() {
        var first = DictationQuestionKeyNormalizer.sha256Hex("apple");
        var second = DictationQuestionKeyNormalizer.sha256Hex("apple");
        var other = DictationQuestionKeyNormalizer.sha256Hex("banana");

        assertEquals(64, first.length());
        assertEquals(first, second);
        assertNotEquals(first, other);
    }

    @Test
    void truncate_handlesNullAndLongStrings() {
        assertEquals(null, DictationQuestionKeyNormalizer.truncate(null, 5));
        assertEquals("abc", DictationQuestionKeyNormalizer.truncate("abc", 5));
        assertEquals("abcde", DictationQuestionKeyNormalizer.truncate("abcdefg", 5));
    }
}
