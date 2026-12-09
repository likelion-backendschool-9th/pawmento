package com.pawmento.notice.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.GetMemberQuery;
import com.pawmento.member.application.port.in.GetMemberUseCase;
import com.pawmento.notice.application.exception.NoticeAdminDeniedException;
import com.pawmento.notice.application.port.out.CheckNoticeAdminAccessPort;

import lombok.RequiredArgsConstructor;

// 문의하기의 InquiryAdminAccessAdapter와 같은 방식이다. member 패키지는 바꾸지 않는다 (#1065-R5)
@Component
@RequiredArgsConstructor
class NoticeAdminAccessAdapter implements CheckNoticeAdminAccessPort {
	private final GetMemberUseCase members;

	@Override
	public void requireAdmin(Long memberId) {
		if (memberId == null || memberId <= 0) throw new NoticeAdminDeniedException();
		try {
			if (!"ADMIN".equals(members.get(new GetMemberQuery(memberId)).role()))
				throw new NoticeAdminDeniedException();
		} catch (MemberNotFoundException missing) {
			throw new NoticeAdminDeniedException();
		}
	}
}
