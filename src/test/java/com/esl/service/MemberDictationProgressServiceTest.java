package com.esl.service;

import com.esl.dao.dictation.IDictationDAO;
import com.esl.dao.dictation.VocabDAO;
import com.esl.dao.repository.MemberDictationProgressRepository;
import com.esl.dao.repository.MemberDictationQuestionRepository;
import com.esl.entity.dictation.Dictation;
import com.esl.entity.dictation.Vocab;
import com.esl.entity.practice.MemberDictationProgress;
import com.esl.entity.practice.MemberDictationQuestion;
import com.esl.entity.rest.RecordDictationProgressRequest;
import com.esl.enumeration.PracticeType;
import com.esl.model.Member;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MemberDictationProgressServiceTest {

    @Mock private IDictationDAO dictationDAO;
    @Mock private VocabDAO vocabDAO;
    @Mock private MemberScoreService memberScoreService;
    @Mock private MemberDictationProgressRepository progressRepository;
    @Mock private MemberDictationQuestionRepository questionRepository;

    private MemberDictationProgressService service;
    private Member member;

    @BeforeEach
    void setUp() {
        service = new MemberDictationProgressService(
                dictationDAO,
                vocabDAO,
                memberScoreService,
                progressRepository,
                questionRepository,
                new ObjectMapper()
        );

        member = new Member();
        member.setEmailAddress("student@esl.com");
    }

    @Test
    void recordRun_missingDictation_returnsEmpty() {
        when(dictationDAO.get(99L)).thenReturn(null);

        var result = service.recordRun(member, vocabRequest(99L, PracticeType.Spell, question(1L, "apple", true, "apple")));

        assertTrue(result.isEmpty());
        verifyNoInteractions(progressRepository, questionRepository, memberScoreService);
    }

    @Test
    void recordRun_accumulatesVocabAndPuzzleResultsAndDeduplicatesKeys() {
        var dictation = vocabDictation(1L, "Unit 1", "apple", "banana");
        var storedProgress = new MemberDictationProgress()
                .setMember(member)
                .setDictationId(1L)
                .setDictationType(Dictation.DictationType.Vocab)
                .setTotalAttempt(1);
        storedProgress.setId(10L);
        var storedQuestions = new ArrayList<MemberDictationQuestion>();

        when(dictationDAO.get(1L)).thenReturn(dictation);
        when(progressRepository.findByMemberAndDictationId(member, 1L)).thenReturn(Optional.of(storedProgress));
        when(progressRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(questionRepository.findByProgressIdOrderByIdAsc(10L)).thenAnswer(inv -> new ArrayList<>(storedQuestions));
        when(questionRepository.saveAll(any())).thenAnswer(inv -> {
            Iterable<MemberDictationQuestion> items = inv.getArgument(0);
            for (var item : items) {
                if (!storedQuestions.contains(item)) {
                    storedQuestions.add(item);
                }
            }
            return storedQuestions;
        });

        var req = vocabRequest(
                1L,
                PracticeType.Puzzle,
                question(null, "  Apple ", true, "apple"),
                question(null, "apple", false, "aple"),
                question(null, "banana", false, "banan")
        );
        var response = service.recordRun(member, req).orElseThrow();
        var progress = response.progress();

        assertEquals(2, progress.totalAttempt());
        assertEquals("Unit 1", progress.title());
        assertEquals(PracticeType.Puzzle, progress.lastPracticeType());
        assertEquals(1, progress.lastCorrect());
        assertEquals(2, progress.lastWrong());
        assertEquals(33.3, progress.lastScorePct());
        assertEquals(2, progress.questions().size());

        var apple = progress.questions().stream().filter(q -> q.questionKey().equals("apple")).findFirst().orElseThrow();
        assertEquals(1, apple.correct());
        assertEquals(1, apple.wrong());
        assertEquals(false, apple.lastCorrect());
        assertEquals("aple", apple.lastAnswer());

        verify(memberScoreService).addScoreToMember(member, 1);
        verify(vocabDAO, times(3)).persist(any(Vocab.class));
        verify(dictationDAO).persist(dictation);
    }

    @Test
    void recordRun_capsRecentScoresAtFiveNewestEntries() {
        var dictation = articleDictation(3L, "Story 1", "Hello world.");
        var progressHolder = new MemberDictationProgress[1];
        when(dictationDAO.get(3L)).thenReturn(dictation);
        when(progressRepository.findByMemberAndDictationId(eq(member), anyLong()))
                .thenAnswer(inv -> Optional.ofNullable(progressHolder[0]));
        when(progressRepository.save(any())).thenAnswer(inv -> {
            MemberDictationProgress p = inv.getArgument(0);
            p.setId(20L);
            progressHolder[0] = p;
            return p;
        });
        when(questionRepository.findByProgressIdOrderByIdAsc(20L)).thenReturn(List.of());
        when(questionRepository.saveAll(any())).thenAnswer(inv -> copyQuestions(inv.getArgument(0)));

        for (var i = 0; i < 7; i++) {
            var req = new RecordDictationProgressRequest();
            req.dictationId = 3L;
            req.practiceType = (i % 2 == 0) ? PracticeType.Spell : PracticeType.Paper;
            req.mark = i;
            req.questions = List.of(question(null, "Hello  world.", i >= 2, null));
            service.recordRun(member, req);
        }

        var response = service.recordRun(member, vocabRequest(3L, PracticeType.Paper, question(null, "Hello world.", true, null))).orElseThrow();
        var recent = response.progress().recentScores();
        assertEquals(5, recent.size());
        assertEquals(PracticeType.Paper, recent.get(4).type());
        assertEquals(100.0, recent.get(4).pct());
    }

    @Test
    void recordRun_invalidRequest_throwsIllegalArgumentException() {
        var empty = new RecordDictationProgressRequest();
        empty.dictationId = 1L;
        empty.practiceType = PracticeType.Spell;
        empty.questions = List.of();
        assertThrows(IllegalArgumentException.class, () -> service.recordRun(member, empty));

        when(dictationDAO.get(1L)).thenReturn(vocabDictation(1L, "Unit", "apple"));
        var blankKeys = vocabRequest(1L, PracticeType.Spell, question(null, "   ", true, "x"));
        assertThrows(IllegalArgumentException.class, () -> service.recordRun(member, blankKeys));
    }

    private static RecordDictationProgressRequest vocabRequest(
            long dictationId,
            PracticeType type,
            RecordDictationProgressRequest.QuestionResult... results
    ) {
        var req = new RecordDictationProgressRequest();
        req.dictationId = dictationId;
        req.practiceType = type;
        req.questions = List.of(results);
        return req;
    }

    private static RecordDictationProgressRequest.QuestionResult question(
            Long vocabId,
            String key,
            boolean correct,
            String answer
    ) {
        var q = new RecordDictationProgressRequest.QuestionResult();
        q.vocabId = vocabId;
        q.questionKey = key;
        q.correct = correct;
        q.lastAnswer = answer;
        return q;
    }

    private static Dictation vocabDictation(long id, String title, String... words) {
        var d = new Dictation();
        ReflectionTestUtils.setField(d, "id", id);
        d.setTitle(title);
        var vocabs = new ArrayList<Vocab>();
        long nextId = 100L;
        for (var word : words) {
            var v = new Vocab();
            ReflectionTestUtils.setField(v, "id", nextId++);
            v.setWord(word);
            vocabs.add(v);
        }
        d.setVocabs(vocabs);
        return d;
    }

    private static List<MemberDictationQuestion> copyQuestions(Iterable<MemberDictationQuestion> items) {
        var list = new ArrayList<MemberDictationQuestion>();
        items.forEach(list::add);
        return list;
    }

    private static Dictation articleDictation(long id, String title, String article) {
        var d = new Dictation();
        ReflectionTestUtils.setField(d, "id", id);
        d.setTitle(title);
        d.setArticle(article);
        return d;
    }
}
