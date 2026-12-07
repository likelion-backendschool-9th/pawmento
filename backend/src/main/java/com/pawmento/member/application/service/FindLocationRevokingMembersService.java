package com.pawmento.member.application.service;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.FindLocationRevokingMembersQuery;
import com.pawmento.member.application.port.in.FindLocationRevokingMembersUseCase;
import com.pawmento.member.application.port.out.LoadLocationRevocationPort;
import com.pawmento.member.domain.LocationRevocationStatus;

import lombok.RequiredArgsConstructor;

// 한 화면의 작성자는 가족 몇 명이라 겹치는 id를 빼고 한 명씩 가장 최근 작업 상태를 읽는다.
// 회원 행을 읽지 않으므로 하드 삭제된 작성자도 오류 없이 빠진다 (#776)
@Service
@RequiredArgsConstructor
public class FindLocationRevokingMembersService implements FindLocationRevokingMembersUseCase {
	private final LoadLocationRevocationPort loadLocationRevocationPort;

	@Override
	@Transactional(readOnly = true)
	public Set<Long> find(FindLocationRevokingMembersQuery query) {
		return query.memberIds().stream()
				.distinct()
				.filter(id -> loadLocationRevocationPort.latestStatus(id) == LocationRevocationStatus.PROCESSING)
				.collect(Collectors.toUnmodifiableSet());
	}
}
