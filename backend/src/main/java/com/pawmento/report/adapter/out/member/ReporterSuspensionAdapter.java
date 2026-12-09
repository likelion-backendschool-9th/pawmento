package com.pawmento.report.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.in.CheckMemberSuspensionUseCase;
import com.pawmento.report.application.port.out.CheckReporterSuspensionPort;

import lombok.RequiredArgsConstructor;

// 정지 확인을 member에 맡긴다. member의 입력 포트만 부른다 (#1017-R3)
@Component
@RequiredArgsConstructor
class ReporterSuspensionAdapter implements CheckReporterSuspensionPort {

	private final CheckMemberSuspensionUseCase suspensions;

	@Override
	public void requireNotSuspended(Long memberId) {
		suspensions.requireNotSuspended(memberId);
	}

}
