package com.esl.controller;

import com.esl.dao.MemberDAO;
import com.esl.dao.repository.PracticeHistoryRepository;
import com.esl.entity.practice.PracticeHistory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(value = "/practice-history")
public class PracticeHistoryController implements MemberAware {
    @Autowired PracticeHistoryRepository practiceHistoryRepository;
	@Autowired MemberDAO memberDAO;

	@Override public MemberDAO getMemberDAO() { return memberDAO; }

    @RequestMapping(value = "/get-all")
    public ResponseEntity<List<PracticeHistory>> getAll() {
		return getSecurityContextMember()
				.map(member -> ResponseEntity.ok(
						practiceHistoryRepository.findByMember(member, Sort.by(Sort.Direction.DESC, "createdDate", "id"))
				))
				.orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
	}
}
