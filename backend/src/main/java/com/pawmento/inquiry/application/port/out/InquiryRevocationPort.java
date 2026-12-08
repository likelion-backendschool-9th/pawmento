package com.pawmento.inquiry.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.pawmento.inquiry.domain.Inquiry;
import com.pawmento.inquiry.domain.InquiryRevocation;
import com.pawmento.inquiry.domain.InquiryStatus;

// 위치 철회 처리의 준비·결과 트랜잭션에서 쓴다 (#956-R6). 모두 트랜잭션 안에서 부른다
public interface InquiryRevocationPort {

	// 문의 행을 잠그고 읽는다. 두 관리자가 동시에 눌러도 요청 ID와 결과가 하나씩만 생긴다
	Optional<Inquiry> lock(Long inquiryId);

	// 요청 ID는 처음 한 번만 쓴다
	void assignRequestId(Long inquiryId, UUID requestId);

	// 결과는 처음 한 번만 쓰고, 상태를 status로 바꾸고 version을 1 올린다
	void record(Long inquiryId, InquiryRevocation revocation, InquiryStatus status);
}
