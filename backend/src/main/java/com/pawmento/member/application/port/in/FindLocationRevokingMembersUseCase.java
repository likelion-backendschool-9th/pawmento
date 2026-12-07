package com.pawmento.member.application.port.in;

import java.util.Set;

// 다른 도메인이 위치를 보여 주기 전에 묻는다. 전체 철회의 파기가 끝나기 전(PROCESSING)에도 철회 대상 위치를 숨긴다 (#597 경합 5, #776)
public interface FindLocationRevokingMembersUseCase {

	// 받은 id 중 가장 최근 전체 철회 작업이 PROCESSING인 회원 id. 없는 회원은 작업도 없어 들지 않는다
	Set<Long> find(FindLocationRevokingMembersQuery query);
}
