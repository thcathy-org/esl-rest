package com.esl.controller.member;

import com.esl.controller.MemberAware;
import com.esl.dao.MemberDAO;
import com.esl.entity.dictation.Dictation;
import com.esl.entity.rest.MemberDictationProgressDetailDto;
import com.esl.entity.rest.MemberDictationProgressSummaryDto;
import com.esl.entity.rest.RecordDictationProgressRequest;
import com.esl.entity.rest.RecordDictationProgressResponse;
import com.esl.model.Member;
import com.esl.service.MemberDictationProgressService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Optional;
import java.util.function.Function;

@RestController
@RequestMapping("/member/dictation/progress")
public class MemberDictationProgressController implements MemberAware {
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;

    @Autowired private MemberDictationProgressService progressService;
    @Autowired private MemberDAO memberDAO;

    @Override
    public MemberDAO getMemberDAO() { return memberDAO; }

    @PostMapping("/record")
    public ResponseEntity<RecordDictationProgressResponse> record(@RequestBody RecordDictationProgressRequest request) {
        return withMember(member -> progressService.recordRun(member, request)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build()));
    }

    @GetMapping
    public ResponseEntity<Page<MemberDictationProgressSummaryDto>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + DEFAULT_PAGE_SIZE) int size,
            @RequestParam(required = false) Dictation.DictationType type,
            @RequestParam(defaultValue = "" + MemberDictationProgressService.DEFAULT_LEARNT_TARGET) int learntTarget
    ) {
        return withMember(member -> {
            var safePage = Math.max(0, page);
            var safeSize = Math.min(MAX_PAGE_SIZE, Math.max(1, size));
            var pageable = PageRequest.of(safePage, safeSize);
            return ResponseEntity.ok(progressService.listForMember(member, Optional.ofNullable(type), learntTarget, pageable));
        });
    }

    @GetMapping("/{dictationId}")
    public ResponseEntity<MemberDictationProgressDetailDto> detail(
            @PathVariable long dictationId,
            @RequestParam(defaultValue = "" + MemberDictationProgressService.DEFAULT_LEARNT_TARGET) int learntTarget
    ) {
        return withMember(member -> progressService.getDetail(member, dictationId, learntTarget)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build()));
    }

    @DeleteMapping("/{dictationId}")
    public ResponseEntity<Void> delete(@PathVariable long dictationId) {
        return withMember(member -> {
            progressService.deleteProgress(member, dictationId);
            return ResponseEntity.noContent().build();
        });
    }

    private <T> ResponseEntity<T> withMember(Function<Member, ResponseEntity<T>> action) {
        return getSecurityContextMember()
                .map(action)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }
}
