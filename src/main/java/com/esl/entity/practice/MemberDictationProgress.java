package com.esl.entity.practice;

import com.esl.entity.dictation.Dictation;
import com.esl.enumeration.PracticeType;
import com.esl.model.Member;
import jakarta.persistence.*;

import java.io.Serializable;
import java.util.Date;

@Entity
@Table(
        name = "MEMBER_DICTATION_PROGRESS",
        uniqueConstraints = @UniqueConstraint(
                name = "UK_MEMBER_DICTATION_PROGRESS_MEMBER_DICTATION",
                columnNames = {"MEMBER_ID", "DICTATION_ID"}
        )
)
public class MemberDictationProgress implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ID")
    private long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "MEMBER_ID", nullable = false)
    private Member member;

    @Column(name = "DICTATION_ID", nullable = false)
    private long dictationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "DICTATION_TYPE", nullable = false, length = 16)
    private Dictation.DictationType dictationType;

    @Column(name = "TOTAL_ATTEMPT", nullable = false)
    private int totalAttempt;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "LAST_PRACTICE_DATE", nullable = false)
    private Date lastPracticeDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "LAST_PRACTICE_TYPE", nullable = false, length = 16)
    private PracticeType lastPracticeType;

    @Column(name = "LAST_CORRECT", nullable = false)
    private int lastCorrect;

    @Column(name = "LAST_WRONG", nullable = false)
    private int lastWrong;

    @Column(name = "LAST_SCORE_PCT", nullable = false)
    private double lastScorePct;

    @Column(name = "RECENT_SCORES_JSON", columnDefinition = "TEXT")
    private String recentScoresJson;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "CREATED_DATE", nullable = false)
    private Date createdDate;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "LAST_UPDATED_DATE", nullable = false)
    private Date lastUpdatedDate;

    public MemberDictationProgress() {}

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public Member getMember() { return member; }
    public MemberDictationProgress setMember(Member member) {
        this.member = member;
        return this;
    }

    public long getDictationId() { return dictationId; }
    public MemberDictationProgress setDictationId(long dictationId) {
        this.dictationId = dictationId;
        return this;
    }

    public Dictation.DictationType getDictationType() { return dictationType; }
    public MemberDictationProgress setDictationType(Dictation.DictationType dictationType) {
        this.dictationType = dictationType;
        return this;
    }

    public int getTotalAttempt() { return totalAttempt; }
    public MemberDictationProgress setTotalAttempt(int totalAttempt) {
        this.totalAttempt = totalAttempt;
        return this;
    }

    public Date getLastPracticeDate() { return lastPracticeDate; }
    public MemberDictationProgress setLastPracticeDate(Date lastPracticeDate) {
        this.lastPracticeDate = lastPracticeDate;
        return this;
    }

    public PracticeType getLastPracticeType() { return lastPracticeType; }
    public MemberDictationProgress setLastPracticeType(PracticeType lastPracticeType) {
        this.lastPracticeType = lastPracticeType;
        return this;
    }

    public int getLastCorrect() { return lastCorrect; }
    public MemberDictationProgress setLastCorrect(int lastCorrect) {
        this.lastCorrect = lastCorrect;
        return this;
    }

    public int getLastWrong() { return lastWrong; }
    public MemberDictationProgress setLastWrong(int lastWrong) {
        this.lastWrong = lastWrong;
        return this;
    }

    public double getLastScorePct() { return lastScorePct; }
    public MemberDictationProgress setLastScorePct(double lastScorePct) {
        this.lastScorePct = lastScorePct;
        return this;
    }

    public String getRecentScoresJson() { return recentScoresJson; }
    public MemberDictationProgress setRecentScoresJson(String recentScoresJson) {
        this.recentScoresJson = recentScoresJson;
        return this;
    }

    public Date getCreatedDate() { return createdDate; }
    public MemberDictationProgress setCreatedDate(Date createdDate) {
        this.createdDate = createdDate;
        return this;
    }

    public Date getLastUpdatedDate() { return lastUpdatedDate; }
    public MemberDictationProgress setLastUpdatedDate(Date lastUpdatedDate) {
        this.lastUpdatedDate = lastUpdatedDate;
        return this;
    }
}
