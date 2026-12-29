package com.esl.entity.rest;

import com.esl.entity.dictation.Dictation;
import com.esl.enumeration.PracticeType;

import java.util.Date;
import java.util.List;

public record MemberDictationProgressSummaryDto(
        long dictationId,
        String title,
        Dictation.DictationType dictationType,
        int totalAttempt,
        Date lastPracticeDate,
        PracticeType lastPracticeType,
        int lastCorrect,
        int lastWrong,
        double lastScorePct,
        List<RecentScoreDto> recentScores,
        long learntCount,
        long trackedCount
) {}
