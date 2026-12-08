package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.LoadRetainedMembersPort;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.MemberStatus;

import lombok.RequiredArgsConstructor;

// 관리자 회원 목록용으로 보관 대상 회원을 한 페이지 읽는다 (#959)
@Component
@RequiredArgsConstructor
class RetainedMembersPersistenceAdapter implements LoadRetainedMembersPort {

	private final MemberJpaRepository jpaRepository;

	@Override
	public List<Member> loadRetainedBefore(long beforeId, Instant cutoff, int limit) {
		return jpaRepository.findRetainedBefore(beforeId, MemberStatus.WITHDRAWN, cutoff, PageRequest.ofSize(limit)).stream()
				.map(MemberJpaEntity::toDomain)
				.toList();
	}
}
