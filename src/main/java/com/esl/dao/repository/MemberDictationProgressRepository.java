package com.esl.dao.repository;

import com.esl.entity.dictation.Dictation;
import com.esl.entity.practice.MemberDictationProgress;
import com.esl.model.Member;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface MemberDictationProgressRepository extends JpaRepository<MemberDictationProgress, Long> {
    interface DictationTitleProjection {
        Long getId();
        String getTitle();
    }

    Optional<MemberDictationProgress> findByMemberAndDictationId(Member member, long dictationId);

    Page<MemberDictationProgress> findByMemberOrderByLastPracticeDateDescIdDesc(Member member, Pageable pageable);

    Page<MemberDictationProgress> findByMemberAndDictationTypeOrderByLastPracticeDateDescIdDesc(
            Member member,
            Dictation.DictationType dictationType,
            Pageable pageable
    );

    @Query("select d.id as id, d.title as title from Dictation d where d.id in :dictationIds")
    List<DictationTitleProjection> findDictationTitlesByIds(@Param("dictationIds") Collection<Long> dictationIds);

    @Modifying(flushAutomatically = true)
    @Query("delete from MemberDictationProgress p where p.dictationId = ?1")
    int deleteByDictationId(long dictationId);

    @Modifying(flushAutomatically = true)
    @Query("delete from MemberDictationProgress p where p.member = ?1")
    int deleteByMember(Member member);
}
