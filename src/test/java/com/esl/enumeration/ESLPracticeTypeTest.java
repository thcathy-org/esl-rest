package com.esl.enumeration;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ESLPracticeTypeTest {

    @Test
    void ordinalsMatchPersistedDatabaseValues() {
        assertEquals(0, ESLPracticeType.PhoneticPractice.ordinal());
        assertEquals(1, ESLPracticeType.PhoneticSymbolPractice.ordinal());
        assertEquals(2, ESLPracticeType.VocabPractice.ordinal());
        assertEquals(3, ESLPracticeType.IrregularVerbPractice.ordinal());
        assertEquals(4, ESLPracticeType.VocabDictation.ordinal());
        assertEquals(5, ESLPracticeType.SentenceDictation.ordinal());
    }
}
