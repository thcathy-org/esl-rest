package com.esl.entity.rest;

import com.esl.enumeration.PracticeType;

import java.util.Date;

public record RecentScoreDto(Date at, PracticeType type, int correct, int wrong, double pct) {}
