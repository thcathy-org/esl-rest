package com.esl.controller.member;

import com.esl.TestService;
import com.esl.dao.MemberDAO;
import com.esl.dao.dictation.DictationDAO;
import com.esl.dao.repository.MemberDictationProgressRepository;
import com.esl.dao.repository.MemberDictationQuestionRepository;
import com.esl.entity.dictation.Dictation;
import com.esl.entity.rest.SaveDictationProgressRequest;
import com.esl.enumeration.PracticeType;
import com.esl.service.DictationService;
import com.esl.service.MemberDictationProgressService;
import com.esl.utils.MockMvcUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static com.esl.security.JWTAuthorizationFilter.TESTING_HEADER;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@RunWith(SpringRunner.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
public class MemberDictationProgressControllerTests {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private TestService testService;
    @Autowired private MemberDAO memberDAO;
    @Autowired private DictationDAO dictationDAO;
    @Autowired private DictationService dictationService;
    @Autowired private MemberDictationProgressService progressService;
    @Autowired private MemberDictationProgressRepository progressRepository;
    @Autowired private MemberDictationQuestionRepository questionRepository;

    @Before
    public void setUp() {
        progressService.deleteByMember(testService.getTester1());
    }

    @After
    public void tearDown() {
        progressService.deleteByMember(testService.getTester1());
    }

    @Test
    public void saveListDetailDelete_roundTripWorks() throws Exception {
        // Record vocab dictation (id=1) twice for "apple" (2 correct) and "zoo" (1 correct, 1 wrong)
        var run1 = progressRequest(1L, PracticeType.Spell, q("Apple", true, "apple"), q("zoo", true, "zoo"));
        var run2 = progressRequest(1L, PracticeType.Puzzle, q("apple", true, "apple"), q("zoo", false, "zo"));
        var articleRun = progressRequest(3L, PracticeType.Paper, q("It is a sentence dictation", true, null));

        mockMvc.perform(MockMvcUtils.postWithUserId("/member/dictation/progress/save", objectMapper.writeValueAsString(run1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dictation.id", is(1)))
                .andExpect(jsonPath("$.progress.totalAttempt", is(1)))
                .andExpect(jsonPath("$.progress.lastPracticeType", is("Spell")));

        mockMvc.perform(MockMvcUtils.postWithUserId("/member/dictation/progress/save", objectMapper.writeValueAsString(run2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.progress.totalAttempt", is(2)))
                .andExpect(jsonPath("$.progress.lastPracticeType", is("Puzzle")))
                .andExpect(jsonPath("$.progress.recentScores", hasSize(2)));

        mockMvc.perform(MockMvcUtils.postWithUserId("/member/dictation/progress/save", objectMapper.writeValueAsString(articleRun)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.progress.dictationType", is("Article")));

        // Live titles resolved from dictation table
        var dictation1Title = dictationDAO.get(1L).getTitle();
        var dictation3Title = dictationDAO.get(3L).getTitle();
        mockMvc.perform(get("/member/dictation/progress").header(TESTING_HEADER, "tester@esl.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].dictationId", is(3)))
                .andExpect(jsonPath("$.content[0].title", is(dictation3Title)))
                .andExpect(jsonPath("$.content[1].dictationId", is(1)))
                .andExpect(jsonPath("$.content[1].title", is(dictation1Title)));

        // Filter by type=Vocab
        mockMvc.perform(get("/member/dictation/progress?type=Vocab").header(TESTING_HEADER, "tester@esl.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].dictationId", is(1)));

        // Pagination (size is BE-owned via MemberDictationProgress.PageSize)
        var tester1 = testService.getTester1();
        var page0 = progressService.listForMember(tester1, Optional.empty(), PageRequest.of(0, 1));
        var page1 = progressService.listForMember(tester1, Optional.empty(), PageRequest.of(1, 1));
        assertEquals(2L, page0.getTotalElements());
        assertEquals(1, page0.getContent().size());
        assertEquals(3L, page0.getContent().get(0).dictationId());
        assertEquals(1, page1.getContent().size());
        assertEquals(1L, page1.getContent().get(0).dictationId());

        mockMvc.perform(get("/member/dictation/progress?page=-1").header(TESTING_HEADER, "tester@esl.com"))
                .andExpect(status().isBadRequest());

        // Detail endpoint
        mockMvc.perform(get("/member/dictation/progress/1").header(TESTING_HEADER, "tester@esl.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title", is(dictation1Title)))
                .andExpect(jsonPath("$.questions", hasSize(2)))
                .andExpect(jsonPath("$.questions[0].questionKey", is("apple")))
                .andExpect(jsonPath("$.questions[0].correct", is(2)))
                .andExpect(jsonPath("$.questions[1].questionKey", is("zoo")))
                .andExpect(jsonPath("$.questions[1].wrong", is(1)))
                .andExpect(jsonPath("$.questions[1].lastCorrect", is(false)));

        // Reset/delete progress
        mockMvc.perform(delete("/member/dictation/progress/1").header(TESTING_HEADER, "tester@esl.com"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/member/dictation/progress/1").header(TESTING_HEADER, "tester@esl.com"))
                .andExpect(status().isNotFound());
    }

    @Test
    public void save_missingDictation_returns404() throws Exception {
        var req = progressRequest(999999L, PracticeType.Spell, q("apple", true, "apple"));
        mockMvc.perform(MockMvcUtils.postWithUserId("/member/dictation/progress/save", objectMapper.writeValueAsString(req)))
                .andExpect(status().isNotFound());
    }

    @Test
    public void save_invalidRequest_returns400() throws Exception {
        var emptyQuestions = progressRequest(1L, PracticeType.Spell);
        mockMvc.perform(MockMvcUtils.postWithUserId("/member/dictation/progress/save", objectMapper.writeValueAsString(emptyQuestions)))
                .andExpect(status().isBadRequest());

        var missingPracticeType = progressRequest(1L, null, q("apple", true, "apple"));
        mockMvc.perform(MockMvcUtils.postWithUserId("/member/dictation/progress/save", objectMapper.writeValueAsString(missingPracticeType)))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void crossMemberIsolation_otherMemberCannotReadOrDeleteProgress() throws Exception {
        var req = progressRequest(1L, PracticeType.Spell, q("apple", true, "apple"));
        mockMvc.perform(MockMvcUtils.postWithUserId("/member/dictation/progress/save", objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/member/dictation/progress/1").header(TESTING_HEADER, "tester2@esl.com"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/member/dictation/progress/1").header(TESTING_HEADER, "tester2@esl.com"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/member/dictation/progress/1").header(TESTING_HEADER, "tester@esl.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAttempt", is(1)));
    }

    @Test
    public void deleteDictation_removesProgressAndQuestionsForAllMembers() {
        var tester1 = testService.getTester1();
        var tester2 = memberDAO.get(2L);
        var dictation = testService.withDictation(tester1, Dictation.Source.FillIn);
        var req = progressRequest(dictation.getId(), PracticeType.Spell, q("word1", true, "word1"));

        progressService.save(tester1, req).orElseThrow();
        progressService.save(tester2, req).orElseThrow();
        var p1 = progressRepository.findByMemberAndDictationId(tester1, dictation.getId()).orElseThrow();
        var p2 = progressRepository.findByMemberAndDictationId(tester2, dictation.getId()).orElseThrow();

        dictationService.deleteDictation(tester1.getEmailAddress(), dictation.getId());

        assertTrue(progressRepository.findById(p1.getId()).isEmpty());
        assertTrue(progressRepository.findById(p2.getId()).isEmpty());
        assertTrue(questionRepository.findByProgressIdOrderByIdAsc(p1.getId()).isEmpty());
        assertTrue(questionRepository.findByProgressIdOrderByIdAsc(p2.getId()).isEmpty());
    }

    @Test
    public void unauthenticatedRequests_areRejected() throws Exception {
        var req = progressRequest(1L, PracticeType.Spell, q("apple", true, "apple"));
        mockMvc.perform(get("/member/dictation/progress"))
                .andExpect(status().is4xxClientError());
        mockMvc.perform(delete("/member/dictation/progress/1"))
                .andExpect(status().is4xxClientError());
        mockMvc.perform(post("/member/dictation/progress/save")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().is4xxClientError());
    }

    private static SaveDictationProgressRequest progressRequest(
            long dictationId,
            PracticeType type,
            SaveDictationProgressRequest.QuestionResult... results
    ) {
        var req = new SaveDictationProgressRequest();
        req.dictationId = dictationId;
        req.practiceType = type;
        req.questions = List.of(results);
        return req;
    }

    private static SaveDictationProgressRequest.QuestionResult q(String key, boolean correct, String answer) {
        var result = new SaveDictationProgressRequest.QuestionResult();
        result.questionKey = key;
        result.correct = correct;
        result.lastAnswer = answer;
        return result;
    }
}
