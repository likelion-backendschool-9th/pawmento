package com.pawmento.map.adapter.out.member;

import java.util.function.Supplier;

import org.springframework.stereotype.Component;

import com.pawmento.map.application.port.out.LockMemberLocationPort;
import com.pawmento.member.application.port.in.MemberLocationGateUseCase;

import lombok.RequiredArgsConstructor;

// 회원 위치 게이트를 member의 입력 포트로 잡는다 (#979 리뷰)
@Component
@RequiredArgsConstructor
class MapMemberLocationGateAdapter implements LockMemberLocationPort {

	private final MemberLocationGateUseCase memberLocationGate;

	@Override
	public <T> T execute(Long memberId, Supplier<T> action) {
		return memberLocationGate.execute(memberId, action);
	}

}
