package com.esl.entity.rest;

import com.esl.entity.dictation.Dictation;

public record RecordDictationProgressResponse(Dictation dictation, MemberDictationProgressDetailDto progress) {}
