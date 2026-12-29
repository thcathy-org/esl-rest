package com.esl.entity.rest;

import java.util.Date;

public record MemberDictationQuestionDto(
        String questionKey,
        int correct,
        int wrong,
        Boolean lastCorrect,
        String lastAnswer,
        Date lastPracticeDate
) {}
