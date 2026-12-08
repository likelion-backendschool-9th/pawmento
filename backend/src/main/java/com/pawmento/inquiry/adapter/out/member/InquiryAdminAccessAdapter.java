package com.pawmento.inquiry.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.inquiry.application.exception.InquiryAdminDeniedException;
import com.pawmento.inquiry.application.port.out.CheckInquiryAdminAccessPort;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.GetMemberQuery;
import com.pawmento.member.application.port.in.GetMemberUseCase;

import lombok.RequiredArgsConstructor;

// 질문 관리의 QuestionAdminAccessAdapter와 같은 방식이다 (#956-R5)
@Component
@RequiredArgsConstructor
class InquiryAdminAccessAdapter implements CheckInquiryAdminAccessPort {
	private final GetMemberUseCase members;

	@Override
	public void requireAdmin(Long memberId) {
		if (memberId == null || memberId <= 0) throw new InquiryAdminDeniedException();
		try {
			if (!"ADMIN".equals(members.get(new GetMemberQuery(memberId)).role()))
				throw new InquiryAdminDeniedException();
		} catch (MemberNotFoundException missing) {
			throw new InquiryAdminDeniedException();
		}
	}
}
