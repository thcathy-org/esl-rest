package com.esl.entity.rest;

import com.esl.enumeration.PracticeType;

import java.util.List;

public class RecordDictationProgressRequest {
    public long dictationId;
    public PracticeType practiceType;
    public Integer mark;
    public Integer learntTarget;
    public List<QuestionResult> questions;

    public static class QuestionResult {
        public Long vocabId;
        public String questionKey;
        public boolean correct;
        public String lastAnswer;
    }
}
