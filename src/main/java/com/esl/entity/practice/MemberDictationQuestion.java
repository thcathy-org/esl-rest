package com.esl.entity.practice;

import jakarta.persistence.*;

import java.io.Serializable;
import java.util.Date;

@Entity
@Table(
        name = "MEMBER_DICTATION_QUESTION",
        uniqueConstraints = @UniqueConstraint(
                name = "UK_MEMBER_DICTATION_QUESTION_KEY",
                columnNames = {"MEMBER_DICTATION_PROGRESS_ID", "QUESTION_KEY_HASH"}
        )
)
public class MemberDictationQuestion implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ID")
    private long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "MEMBER_DICTATION_PROGRESS_ID", nullable = false)
    private MemberDictationProgress progress;

    @Column(name = "QUESTION_KEY_HASH", nullable = false, length = 64)
    private String questionKeyHash;

    @Column(name = "QUESTION_KEY", nullable = false, length = 500)
    private String questionKey;

    @Column(name = "CORRECT", nullable = false)
    private int correct;

    @Column(name = "WRONG", nullable = false)
    private int wrong;

    @Column(name = "LAST_CORRECT")
    private Boolean lastCorrect;

    @Column(name = "LAST_ANSWER", length = 500)
    private String lastAnswer;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "LAST_PRACTICE_DATE", nullable = false)
    private Date lastPracticeDate;

    public MemberDictationQuestion() {}

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public MemberDictationProgress getProgress() { return progress; }
    public MemberDictationQuestion setProgress(MemberDictationProgress progress) {
        this.progress = progress;
        return this;
    }

    public String getQuestionKeyHash() { return questionKeyHash; }
    public MemberDictationQuestion setQuestionKeyHash(String questionKeyHash) {
        this.questionKeyHash = questionKeyHash;
        return this;
    }

    public String getQuestionKey() { return questionKey; }
    public MemberDictationQuestion setQuestionKey(String questionKey) {
        this.questionKey = questionKey;
        return this;
    }

    public int getCorrect() { return correct; }
    public MemberDictationQuestion setCorrect(int correct) {
        this.correct = correct;
        return this;
    }

    public int getWrong() { return wrong; }
    public MemberDictationQuestion setWrong(int wrong) {
        this.wrong = wrong;
        return this;
    }

    public Boolean getLastCorrect() { return lastCorrect; }
    public MemberDictationQuestion setLastCorrect(Boolean lastCorrect) {
        this.lastCorrect = lastCorrect;
        return this;
    }

    public String getLastAnswer() { return lastAnswer; }
    public MemberDictationQuestion setLastAnswer(String lastAnswer) {
        this.lastAnswer = lastAnswer;
        return this;
    }

    public Date getLastPracticeDate() { return lastPracticeDate; }
    public MemberDictationQuestion setLastPracticeDate(Date lastPracticeDate) {
        this.lastPracticeDate = lastPracticeDate;
        return this;
    }
}
