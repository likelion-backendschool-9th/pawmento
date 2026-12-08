package com.pawmento.report.adapter.out.post;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.in.HidePostForReportUseCase;
import com.pawmento.report.application.port.out.HideReportTargetPort;
import com.pawmento.report.domain.TargetType;

import lombok.RequiredArgsConstructor;

// 신고 처리(RESOLVED)에서 글을 community의 숨김 입력 포트로 숨긴다. 그 포트는 부르는 쪽 트랜잭션에 참여한다.
// 버전 충돌 예외(409)는 바꾸지 않고 그대로 올려 신고 갱신까지 롤백한다 (#92 Q3·Q5)
@Component
@RequiredArgsConstructor
class PostHideAdapter implements HideReportTargetPort {

	private final HidePostForReportUseCase hidePostForReportUseCase;

	@Override
	public void hide(TargetType type, Long targetId, Long expectedVersion) {
		switch (type) {
			case POST -> hidePostForReportUseCase.hide(targetId, expectedVersion);
		}
	}

}
