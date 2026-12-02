package com.pawmento.member.application.port.in;

import java.util.Set;

// 다른 도메인이 작성자를 "탈퇴한 회원입니다"로 보여 줄지 정할 때 쓴다 (#361-S18, #155-R7)
public interface FindWithdrawnMembersUseCase {

	// 받은 id 중 탈퇴 대기(WITHDRAWN)이거나 이미 지워져 없는 회원 id
	Set<Long> find(FindWithdrawnMembersQuery query);
}
