package com.pawmento.member.application.service;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.FindWithdrawnMembersQuery;
import com.pawmento.member.application.port.in.FindWithdrawnMembersUseCase;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// 탈퇴 대기는 행이 남아 상태로, 하드 삭제는 행이 없어서 알 수 있다. 둘 다 "탈퇴한 회원"이다 (#361-S18, #155-R7)
@Service
@RequiredArgsConstructor
public class FindWithdrawnMembersService implements FindWithdrawnMembersUseCase {
	private final LoadMemberPort loadMemberPort;

	@Override
	@Transactional(readOnly = true)
	public Set<Long> find(FindWithdrawnMembersQuery query) {
		if (query.memberIds().isEmpty()) {
			return Set.of();
		}
		// 지금 활동 중인 회원만 고르고, 나머지(탈퇴 대기·없음)를 돌려준다
		Set<Long> activeIds = loadMemberPort.loadAllByIds(query.memberIds()).stream()
				.filter(member -> !member.isWithdrawn())
				.map(Member::getId)
				.collect(Collectors.toSet());
		return query.memberIds().stream()
				.filter(id -> !activeIds.contains(id))
				.collect(Collectors.toSet());
	}
}
