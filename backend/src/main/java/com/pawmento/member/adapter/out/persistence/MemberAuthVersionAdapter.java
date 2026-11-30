package com.pawmento.member.adapter.out.persistence;

import java.util.OptionalInt;

import org.springframework.stereotype.Component;

import com.pawmento.global.security.AuthVersionReader;

import lombok.RequiredArgsConstructor;

// 로그인한 요청마다 토큰 세대를 확인하려고 회원 행의 auth_version을 읽는다 (#155-S2)
@Component
@RequiredArgsConstructor
class MemberAuthVersionAdapter implements AuthVersionReader {

	private final MemberJpaRepository jpaRepository;

	@Override
	public OptionalInt currentAuthVersion(Long memberId) {
		return jpaRepository.findById(memberId)
				.map(member -> OptionalInt.of(member.getAuthVersion()))
				.orElse(OptionalInt.empty());
	}

}