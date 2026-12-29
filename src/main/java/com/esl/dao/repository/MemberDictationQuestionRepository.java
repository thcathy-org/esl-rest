package com.esl.dao.repository;

import com.esl.entity.practice.MemberDictationQuestion;
import com.esl.model.Member;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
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

    interface ProgressLearntSummary {
        Long getProgressId();
        long getLearntCount();
        long getTrackedCount();
    }

    @Query("select q.progress.id as progressId, " +
           "sum(case when q.correct >= :learntTarget then 1 else 0 end) as learntCount, " +
           "count(q.id) as trackedCount " +
           "from MemberDictationQuestion q " +
           "where q.progress.id in :progressIds " +
           "group by q.progress.id")
    List<ProgressLearntSummary> summarizeLearntByProgressIds(
            @Param("progressIds") Collection<Long> progressIds,
            @Param("learntTarget") int learntTarget
    );
}
