package com.pawmento.community.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.out.CheckMemberSuspensionPort;
import com.pawmento.member.application.port.in.CheckMemberSuspensionUseCase;

import lombok.RequiredArgsConstructor;

// 정지 확인을 member에 맡긴다. member의 입력 포트만 부른다 (#1017-R3)
@Component
@RequiredArgsConstructor
class CommunitySuspensionAdapter implements CheckMemberSuspensionPort {

	private final CheckMemberSuspensionUseCase suspensions;

	@Override
	public void requireNotSuspended(Long memberId) {
		suspensions.requireNotSuspended(memberId);
	}

}
