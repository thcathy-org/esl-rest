package com.esl.service;

import com.esl.dao.dictation.IDictationDAO;
import com.esl.dao.dictation.VocabDAO;
import com.esl.dao.repository.MemberDictationProgressRepository;
import com.esl.dao.repository.MemberDictationQuestionRepository;
import com.esl.entity.dictation.Dictation;
import com.esl.entity.dictation.Vocab;
import com.esl.entity.practice.MemberDictationProgress;
import com.esl.entity.practice.MemberDictationQuestion;
import com.esl.entity.rest.*;
import com.esl.enumeration.PracticeType;
import com.esl.model.Member;
import com.esl.util.DictationQuestionKeyNormalizer;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.*;

@Transactional
@Service
public class MemberDictationProgressService {
    public static final int DEFAULT_LEARNT_TARGET = 3;
    public static final int MIN_LEARNT_TARGET = 1;
    public static final int MAX_LEARNT_TARGET = 20;

    private static final Logger log = LoggerFactory.getLogger(MemberDictationProgressService.class);
    private static final int MAX_RECENT_SCORES = 5;
    private static final int MAX_QUESTION_KEY_LENGTH = 500;
    private static final int MAX_ANSWER_LENGTH = 500;
    private static final TypeReference<List<RecentScoreDto>> RECENT_SCORES_TYPE = new TypeReference<>() {};

    private final IDictationDAO dictationDAO;
    private final VocabDAO vocabDAO;
    private final MemberScoreService memberScoreService;
    private final MemberDictationProgressRepository progressRepository;
    private final MemberDictationQuestionRepository questionRepository;
    private final ObjectMapper objectMapper;

    @Autowired
    public MemberDictationProgressService(
            IDictationDAO dictationDAO,
            VocabDAO vocabDAO,
            MemberScoreService memberScoreService,
            MemberDictationProgressRepository progressRepository,
            MemberDictationQuestionRepository questionRepository,
            ObjectMapper objectMapper
    ) {
        this.dictationDAO = dictationDAO;
        this.vocabDAO = vocabDAO;
        this.memberScoreService = memberScoreService;
        this.progressRepository = progressRepository;
        this.questionRepository = questionRepository;
        this.objectMapper = objectMapper;
    }

    public Optional<RecordDictationProgressResponse> recordRun(Member member, RecordDictationProgressRequest request) {
        if (request == null || request.dictationId <= 0 || request.practiceType == null || CollectionUtils.isEmpty(request.questions)) {
            throw new IllegalArgumentException("dictationId, practiceType, and non-empty questions are required");
        }

        var dictation = dictationDAO.get(request.dictationId);
        if (dictation == null) {
            return Optional.empty();
        }

        var dictationType = dictation.getType();
        var normalizedQuestions = normalizeQuestions(dictationType, request.questions);
        if (normalizedQuestions.isEmpty()) {
            throw new IllegalArgumentException("At least one non-blank questionKey is required");
        }

        var now = new Date();
        var runCorrect = (int) normalizedQuestions.stream().filter(NormalizedQuestion::correct).count();
        var runWrong = normalizedQuestions.size() - runCorrect;
        var runScorePct = Math.round((runCorrect * 1000.0) / normalizedQuestions.size()) / 10.0;

        var progress = progressRepository.findByMemberAndDictationId(member, dictation.getId())
                .orElseGet(() -> new MemberDictationProgress()
                        .setMember(member)
                        .setDictationId(dictation.getId())
                        .setCreatedDate(now)
                        .setTotalAttempt(0));

        var recentScores = appendRecentScore(progress, now, request.practiceType, runCorrect, runWrong, runScorePct);

        progress.setDictationType(dictationType)
                .setTotalAttempt(progress.getTotalAttempt() + 1)
                .setLastPracticeDate(now)
                .setLastPracticeType(request.practiceType)
                .setLastCorrect(runCorrect)
                .setLastWrong(runWrong)
                .setLastScorePct(runScorePct)
                .setRecentScoresJson(writeRecentScores(recentScores))
                .setLastUpdatedDate(now);
        progress = progressRepository.save(progress);

        var allQuestions = upsertQuestions(progress, normalizedQuestions, now);
        updateDictationStats(dictation, dictationType, normalizedQuestions, now);

        var scoreDelta = request.mark != null ? Math.max(0, request.mark) : runCorrect;
        if (scoreDelta > 0) {
            memberScoreService.addScoreToMember(member, scoreDelta);
        }

        var detail = toDetailDto(
                progress,
                dictation.getTitle() == null ? "" : dictation.getTitle(),
                recentScores,
                allQuestions,
                clampLearntTarget(request.learntTarget)
        );
        return Optional.of(new RecordDictationProgressResponse(dictation, detail));
    }

    @Transactional(readOnly = true)
    public Page<MemberDictationProgressSummaryDto> listForMember(
            Member member,
            Optional<Dictation.DictationType> type,
            int learntTarget,
            Pageable pageable
    ) {
        var page = type.map(dictationType -> progressRepository
                        .findByMemberAndDictationTypeOrderByLastPracticeDateDescIdDesc(member, dictationType, pageable))
                .orElseGet(() -> progressRepository
                        .findByMemberOrderByLastPracticeDateDescIdDesc(member, pageable));

        if (page.isEmpty()) {
            return page.map(p -> toSummaryDto(p, "", parseRecentScores(p.getRecentScoresJson()), 0, 0));
        }

        var progressIds = page.getContent().stream().map(MemberDictationProgress::getId).toList();
        var dictationIds = page.getContent().stream().map(MemberDictationProgress::getDictationId).distinct().toList();
        var titlesByDictationId = loadTitlesByDictationId(dictationIds);
        var effectiveTarget = clampLearntTarget(learntTarget);
        var summariesById = new HashMap<Long, MemberDictationQuestionRepository.ProgressLearntSummary>();
        for (var summary : questionRepository.summarizeLearntByProgressIds(progressIds, effectiveTarget)) {
            summariesById.put(summary.getProgressId(), summary);
        }

        return page.map(p -> {
            var summary = summariesById.get(p.getId());
            var learntCount = summary == null ? 0L : summary.getLearntCount();
            var trackedCount = summary == null ? 0L : summary.getTrackedCount();
            var title = titlesByDictationId.getOrDefault(p.getDictationId(), "");
            return toSummaryDto(p, title, parseRecentScores(p.getRecentScoresJson()), learntCount, trackedCount);
        });
    }

    @Transactional(readOnly = true)
    public Optional<MemberDictationProgressDetailDto> getDetail(Member member, long dictationId, int learntTarget) {
        var effectiveTarget = clampLearntTarget(learntTarget);
        return progressRepository.findByMemberAndDictationId(member, dictationId)
                .map(progress -> {
                    var questions = questionRepository.findByProgressIdOrderByIdAsc(progress.getId());
                    var recentScores = parseRecentScores(progress.getRecentScoresJson());
                    var title = loadTitlesByDictationId(List.of(dictationId)).getOrDefault(dictationId, "");
                    return toDetailDto(progress, title, recentScores, questions, effectiveTarget);
                });
    }

    private Map<Long, String> loadTitlesByDictationId(Collection<Long> dictationIds) {
        var titlesById = new HashMap<Long, String>();
        for (var row : progressRepository.findDictationTitlesByIds(dictationIds)) {
            titlesById.put(row.getId(), row.getTitle() == null ? "" : row.getTitle());
        }
        return titlesById;
    }

    static int clampLearntTarget(Integer target) {
        if (target == null) {
            return DEFAULT_LEARNT_TARGET;
        }
        return Math.min(MAX_LEARNT_TARGET, Math.max(MIN_LEARNT_TARGET, target));
    }

    public void deleteProgress(Member member, long dictationId) {
        progressRepository.findByMemberAndDictationId(member, dictationId)
                .ifPresent(progress -> {
                    questionRepository.deleteByProgressId(progress.getId());
                    progressRepository.delete(progress);
                });
    }

    public void deleteByMember(Member member) {
        log.info("delete all MemberDictationProgress by member {}:{}", member.getId(), member.getEmailAddress());
        questionRepository.deleteByMember(member);
        progressRepository.deleteByMember(member);
    }

    private List<RecentScoreDto> appendRecentScore(
            MemberDictationProgress progress,
            Date now,
            PracticeType practiceType,
            int correct,
            int wrong,
            double scorePct
    ) {
        var recentScores = new ArrayList<>(parseRecentScores(progress.getRecentScoresJson()));
        recentScores.add(new RecentScoreDto(now, practiceType, correct, wrong, scorePct));
        if (recentScores.size() > MAX_RECENT_SCORES) {
            return new ArrayList<>(recentScores.subList(recentScores.size() - MAX_RECENT_SCORES, recentScores.size()));
        }
        return recentScores;
    }

    private List<NormalizedQuestion> normalizeQuestions(
            Dictation.DictationType dictationType,
            List<RecordDictationProgressRequest.QuestionResult> questions
    ) {
        var normalized = new ArrayList<NormalizedQuestion>();
        for (var q : questions) {
            if (q == null) {
                continue;
            }
            var key = DictationQuestionKeyNormalizer.normalize(dictationType, q.questionKey);
            if (key.isEmpty()) {
                continue;
            }
            var truncatedKey = DictationQuestionKeyNormalizer.truncate(key, MAX_QUESTION_KEY_LENGTH);
            var keyHash = DictationQuestionKeyNormalizer.sha256Hex(truncatedKey);
            var answer = DictationQuestionKeyNormalizer.truncate(q.lastAnswer, MAX_ANSWER_LENGTH);
            normalized.add(new NormalizedQuestion(q.vocabId, keyHash, truncatedKey, q.correct, answer));
        }
        return normalized;
    }

    private List<MemberDictationQuestion> upsertQuestions(
            MemberDictationProgress progress,
            List<NormalizedQuestion> normalizedQuestions,
            Date now
    ) {
        var existingByHash = new LinkedHashMap<String, MemberDictationQuestion>();
        for (var existing : questionRepository.findByProgressIdOrderByIdAsc(progress.getId())) {
            existingByHash.put(existing.getQuestionKeyHash(), existing);
        }

        var toSave = new LinkedHashSet<MemberDictationQuestion>();
        for (var q : normalizedQuestions) {
            var entity = existingByHash.computeIfAbsent(q.keyHash(), hash -> new MemberDictationQuestion()
                    .setProgress(progress)
                    .setQuestionKeyHash(hash)
                    .setQuestionKey(q.key())
                    .setCorrect(0)
                    .setWrong(0));

            if (q.correct()) {
                entity.setCorrect(entity.getCorrect() + 1);
            } else {
                entity.setWrong(entity.getWrong() + 1);
            }
            entity.setLastCorrect(q.correct())
                    .setLastAnswer(q.lastAnswer())
                    .setLastPracticeDate(now);
            toSave.add(entity);
        }

        questionRepository.saveAll(toSave);
        return new ArrayList<>(existingByHash.values());
    }

    private void updateDictationStats(
            Dictation dictation,
            Dictation.DictationType dictationType,
            List<NormalizedQuestion> normalizedQuestions,
            Date now
    ) {
        dictation.setTotalAttempt(dictation.getTotalAttempt() + 1);
        dictation.setLastPracticeDate(now);

        if (dictationType == Dictation.DictationType.Vocab && !CollectionUtils.isEmpty(dictation.getVocabs())) {
            var vocabsById = new HashMap<Long, Vocab>();
            var vocabsByKey = new HashMap<String, Vocab>();
            for (var v : dictation.getVocabs()) {
                if (v.getId() != null) {
                    vocabsById.put(v.getId(), v);
                }
                var key = DictationQuestionKeyNormalizer.normalize(Dictation.DictationType.Vocab, v.getWord());
                vocabsByKey.putIfAbsent(key, v);
            }

            for (var q : normalizedQuestions) {
                var vocab = q.vocabId() != null ? vocabsById.get(q.vocabId()) : null;
                if (vocab == null) {
                    vocab = vocabsByKey.get(q.key());
                }
                if (vocab == null) {
                    continue;
                }
                if (q.correct()) {
                    vocab.setTotalCorrect(vocab.getTotalCorrect() + 1);
                } else {
                    vocab.setTotalWrong(vocab.getTotalWrong() + 1);
                }
                vocabDAO.persist(vocab);
            }
        }

        dictationDAO.persist(dictation);
    }

    private MemberDictationProgressSummaryDto toSummaryDto(
            MemberDictationProgress progress,
            String title,
            List<RecentScoreDto> recentScores,
            long learntCount,
            long trackedCount
    ) {
        return new MemberDictationProgressSummaryDto(
                progress.getDictationId(),
                title,
                progress.getDictationType(),
                progress.getTotalAttempt(),
                progress.getLastPracticeDate(),
                progress.getLastPracticeType(),
                progress.getLastCorrect(),
                progress.getLastWrong(),
                progress.getLastScorePct(),
                recentScores,
                learntCount,
                trackedCount
        );
    }

    private MemberDictationProgressDetailDto toDetailDto(
            MemberDictationProgress progress,
            String title,
            List<RecentScoreDto> recentScores,
            List<MemberDictationQuestion> questions,
            int learntTarget
    ) {
        var learntCount = questions.stream().filter(q -> q.getCorrect() >= learntTarget).count();
        var questionDtos = questions.stream()
                .map(q -> new MemberDictationQuestionDto(
                        q.getQuestionKey(),
                        q.getCorrect(),
                        q.getWrong(),
                        q.getLastCorrect(),
                        q.getLastAnswer(),
                        q.getLastPracticeDate()
                ))
                .toList();

        var summary = toSummaryDto(progress, title, recentScores, learntCount, questions.size());
        return MemberDictationProgressDetailDto.from(summary, questionDtos);
    }

    private List<RecentScoreDto> parseRecentScores(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            var parsed = objectMapper.readValue(json, RECENT_SCORES_TYPE);
            return parsed == null ? List.of() : parsed;
        } catch (Exception e) {
            log.warn("Failed to parse recentScoresJson; resetting to empty list", e);
            return List.of();
        }
    }

    private String writeRecentScores(List<RecentScoreDto> recentScores) {
        try {
            return objectMapper.writeValueAsString(recentScores);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize recent scores", e);
        }
    }

    private record NormalizedQuestion(Long vocabId, String keyHash, String key, boolean correct, String lastAnswer) {}
}
