package com.esl.entity.rest;

import com.esl.entity.dictation.Dictation;
import com.esl.enumeration.PracticeType;

import java.util.Date;
import java.util.List;

public record MemberDictationProgressDetailDto(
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
        long trackedCount,
        List<MemberDictationQuestionDto> questions
) {
    public static MemberDictationProgressDetailDto from(
            MemberDictationProgressSummaryDto summary,
            List<MemberDictationQuestionDto> questions
    ) {
        return new MemberDictationProgressDetailDto(
                summary.dictationId(),
                summary.title(),
                summary.dictationType(),
                summary.totalAttempt(),
                summary.lastPracticeDate(),
                summary.lastPracticeType(),
                summary.lastCorrect(),
                summary.lastWrong(),
                summary.lastScorePct(),
                summary.recentScores(),
                summary.learntCount(),
                summary.trackedCount(),
                questions
        );
    }
}
