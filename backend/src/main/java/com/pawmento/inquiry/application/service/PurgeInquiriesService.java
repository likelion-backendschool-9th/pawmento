package com.pawmento.inquiry.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.inquiry.application.port.in.PurgeInquiriesUseCase;
import com.pawmento.inquiry.application.port.out.DeleteInquiriesPort;

import lombok.RequiredArgsConstructor;

// 하드 삭제 트랜잭션 안에서만 부른다(다른 정리 포트와 같은 MANDATORY). 다른 정리와 함께 커밋되거나 롤백된다
@Service
@RequiredArgsConstructor
class PurgeInquiriesService implements PurgeInquiriesUseCase {
	private final DeleteInquiriesPort inquiries;

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void deleteWrittenBy(Long memberId) {
		inquiries.deleteByMemberId(memberId);
	}
}
