package com.pawmento.report.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.in.HoldMemberCommand;
import com.pawmento.member.application.port.in.HoldMemberUseCase;
import com.pawmento.report.application.port.out.HoldReportTargetAuthorPort;

import lombok.RequiredArgsConstructor;

// 대상 작성자의 하드 삭제를 member에 맡겨 잡는다. member의 입력 포트만 부른다 (#583)
@Component
@RequiredArgsConstructor
class ReportTargetAuthorAdapter implements HoldReportTargetAuthorPort {

	private final HoldMemberUseCase holdMemberUseCase;

	@Override
	public void hold(Long authorId) {
		holdMemberUseCase.hold(new HoldMemberCommand(authorId));
	}

}
