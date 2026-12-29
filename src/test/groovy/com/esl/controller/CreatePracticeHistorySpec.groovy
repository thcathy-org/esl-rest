package com.esl.controller

import com.esl.TestService
import com.esl.dao.repository.PracticeHistoryRepository
import com.esl.entity.practice.PracticeHistory
import com.esl.entity.rest.CreateDictationHistoryRequest
import com.esl.enumeration.ESLPracticeType
import com.esl.service.PracticeHistoryService
import com.esl.utils.MockMvcUtils
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.data.domain.Sort
import org.springframework.test.context.TestPropertySource
import org.springframework.test.web.servlet.MockMvc
import spock.lang.Specification
import spock.lang.Unroll

import static com.esl.security.JWTAuthorizationFilter.TESTING_HEADER
import static org.hamcrest.Matchers.hasSize
import static org.hamcrest.Matchers.is
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties", properties = ["PracticeHistory.MaxPerMember=10"])
class CreatePracticeHistorySpec extends Specification {
    @Autowired private MockMvc mockMvc
    @Autowired ObjectMapper objectMapper
    @Autowired TestService testService
    @Autowired PracticeHistoryRepository practiceHistoryRepository
    @Autowired PracticeHistoryService practiceHistoryService

    def setup() {
        practiceHistoryService.deleteByMember(testService.tester1)
    }

    @Unroll
    def "Create dictation history will create a new practice history"() {
        when:
        CreateDictationHistoryRequest request = new CreateDictationHistoryRequest()
        request.dictationId = 1
        request.mark = 1
        request.correct = 1
        request.wrong = 2
        request.histories = Collections.EMPTY_LIST
        request.historyJSON = "{json object}"
        this.mockMvc.perform(MockMvcUtils.postWithUserId("/dictation/history/create", objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/json"))
                .andExpect(jsonPath('$.id', is(1)))
        def result = practiceHistoryRepository.findByMember(testService.tester1, Sort.by("createdDate").descending())

        then:
        result.size() == 1
        result[0].historyJSON == "{json object}"
        result[0].correct == 1
        result[0].wrong == 2
        result[0].dictationId == 1
        result[0].eslPracticeType == ESLPracticeType.SentenceDictation
        result[0].createdDate.time <= new Date().time
    }

    @Unroll
    def "Drops the oldest dictation history once MaxPerMember is reached"() {
        when: "create 11 dictation history"
        CreateDictationHistoryRequest request = new CreateDictationHistoryRequest()
        request.dictationId = 1
        request.histories = Collections.EMPTY_LIST
        this.mockMvc.perform(MockMvcUtils.postWithUserId("/dictation/history/create", objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/json"))
                .andExpect(jsonPath('$.id', is(1)))
        (2..11).each {
            request = new CreateDictationHistoryRequest()
            request.dictationId = 3
            request.histories = Collections.EMPTY_LIST
            this.mockMvc.perform(MockMvcUtils.postWithUserId("/dictation/history/create", objectMapper.writeValueAsString(request)))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("application/json"))
                    .andExpect(jsonPath('$.id', is(3)))
        }
        def result = practiceHistoryRepository.findByMember(testService.tester1, Sort.by("createdDate"))

        then: "only the configured cap is stored, and the oldest history is gone"
        result.size() == 10
        result.collect {it.dictationId}.contains(1) == false
    }

    def "Trims all excess oldest rows in one save when legacy count exceeds MaxPerMember"() {
        given: "12 existing rows exceeding MaxPerMember=10"
        long baseTime = System.currentTimeMillis() - 60_000L
        (1..12).each { i ->
            practiceHistoryRepository.save(new PracticeHistory()
                    .setMember(testService.tester1)
                    .setDictationId(100L + i)
                    .setCreatedDate(new Date(baseTime + i * 1_000L))
                    .setCorrect(1)
                    .setWrong(0)
                    .setEslPracticeType(ESLPracticeType.SentenceDictation))
        }

        when: "saving 1 new history"
        CreateDictationHistoryRequest request = new CreateDictationHistoryRequest()
        request.dictationId = 1
        request.correct = 1
        request.wrong = 0
        request.histories = Collections.EMPTY_LIST
        this.mockMvc.perform(MockMvcUtils.postWithUserId("/dictation/history/create", objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath('$.id', is(1)))
        def remainingIds = practiceHistoryRepository.findByMember(testService.tester1, Sort.by("createdDate"))
                .collect { it.dictationId }

        then: "the 3 oldest rows (101, 102, 103) are trimmed and 10 rows remain"
        remainingIds.size() == 10
        !remainingIds.contains(101L)
        !remainingIds.contains(102L)
        !remainingIds.contains(103L)
        remainingIds == (104L..112L).toList() + [1L]
    }

    def "GET /practice-history/get-all returns 401 when unauthenticated"() {
        expect:
        this.mockMvc.perform(get("/practice-history/get-all"))
                .andExpect(status().isUnauthorized())
    }

    def "GET /practice-history/get-all returns histories ordered descending by createdDate when authenticated"() {
        given:
        long baseTime = System.currentTimeMillis() - 10_000L
        practiceHistoryRepository.save(new PracticeHistory()
                .setMember(testService.tester1)
                .setDictationId(1L)
                .setCreatedDate(new Date(baseTime))
                .setCorrect(1)
                .setWrong(1)
                .setEslPracticeType(ESLPracticeType.SentenceDictation))
        practiceHistoryRepository.save(new PracticeHistory()
                .setMember(testService.tester1)
                .setDictationId(3L)
                .setCreatedDate(new Date(baseTime + 5_000L))
                .setCorrect(2)
                .setWrong(0)
                .setEslPracticeType(ESLPracticeType.VocabDictation))

        expect:
        this.mockMvc.perform(get("/practice-history/get-all").header(TESTING_HEADER, "tester@esl.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath('$', hasSize(2)))
                .andExpect(jsonPath('$[0].dictationId', is(3)))
                .andExpect(jsonPath('$[1].dictationId', is(1)))
    }

}
