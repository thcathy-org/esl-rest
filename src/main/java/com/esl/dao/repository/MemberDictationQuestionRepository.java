package com.esl.dao.repository;

import com.esl.entity.practice.MemberDictationQuestion;
import com.esl.model.Member;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MemberDictationQuestionRepository extends JpaRepository<MemberDictationQuestion, Long> {
    List<MemberDictationQuestion> findByProgressIdOrderByIdAsc(long progressId);

    @Modifying(flushAutomatically = true)
    @Query("delete from MemberDictationQuestion q where q.progress.id = ?1")
    int deleteByProgressId(long progressId);

    @Modifying(flushAutomatically = true)
    @Query("delete from MemberDictationQuestion q where q.progress.id in (select p.id from MemberDictationProgress p where p.member = ?1)")
    int deleteByMember(Member member);

    @Modifying(flushAutomatically = true)
    @Query("delete from MemberDictationQuestion q where q.progress.id in (select p.id from MemberDictationProgress p where p.dictationId = ?1)")
    int deleteByDictationId(long dictationId);
}
