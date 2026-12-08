package com.pawmento.report.adapter.out.access;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.in.GetCurrentMemberRoleUseCase;
import com.pawmento.report.application.exception.ReportAdminDeniedException;
import com.pawmento.report.application.port.out.CheckReportAdminAccessPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class ReportAdminAccessAdapter implements CheckReportAdminAccessPort {

	private final GetCurrentMemberRoleUseCase members;

	// 같은 요청에서 먼저 읽어 둔 회원 엔티티가 아니라 지금 DB 역할로 본다.
	// 신고 이미지는 report와 media가 한 요청에서 두 번 확인하므로, 그사이 회수된 역할도 두 번째 확인이 잡아야 한다 (#865 리뷰)
	@Override
	public void requireAdmin(Long memberId) {
		if (memberId == null || memberId <= 0) {
			throw new ReportAdminDeniedException();
		}
		if (!members.currentRole(memberId).map("ADMIN"::equals).orElse(false)) {
			throw new ReportAdminDeniedException();
		}
	}

}
