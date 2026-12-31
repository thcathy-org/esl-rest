package com.esl.entity.rest;

import com.esl.entity.dictation.Dictation;

public record SaveDictationProgressResponse(Dictation dictation, MemberDictationProgressDetailDto progress) {}
