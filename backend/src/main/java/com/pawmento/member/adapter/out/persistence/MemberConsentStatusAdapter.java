package com.pawmento.member.adapter.out.persistence;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.global.security.ConsentStatusReader;

import lombok.RequiredArgsConstructor;

// 동의 전 막기를 켜면 로그인한 요청마다 회원 행을 읽어, 도메인 규칙(Member.needsConsent)으로 판단한다 (#506-S5·S7·S8)
@Component
@RequiredArgsConstructor
class MemberConsentStatusAdapter implements ConsentStatusReader {

	private final MemberJpaRepository jpaRepository;

	@Override
	@Transactional(readOnly = true)
	public boolean needsConsent(Long memberId) {
		return jpaRepository.findById(memberId)
				.map(member -> member.toDomain().needsConsent())
				.orElse(false);
	}

}
