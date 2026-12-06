package com.pawmento.report.adapter.out.access;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.GetMemberQuery;
import com.pawmento.member.application.port.in.GetMemberUseCase;
import com.pawmento.report.application.exception.ReportAdminDeniedException;
import com.pawmento.report.application.port.out.CheckReportAdminAccessPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class ReportAdminAccessAdapter implements CheckReportAdminAccessPort {

	private final GetMemberUseCase members;

	@Override
	public void requireAdmin(Long memberId) {
		if (memberId == null || memberId <= 0) {
			throw new ReportAdminDeniedException();
		}
		try {
			if (!"ADMIN".equals(members.get(new GetMemberQuery(memberId)).role())) {
				throw new ReportAdminDeniedException();
			}
		}
		catch (MemberNotFoundException missing) {
			throw new ReportAdminDeniedException();
		}
	}

}
