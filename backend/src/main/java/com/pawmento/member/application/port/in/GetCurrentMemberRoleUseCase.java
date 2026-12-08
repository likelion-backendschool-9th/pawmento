package com.pawmento.member.application.port.in;

import java.util.Optional;

// 회원의 지금 역할(USER·ADMIN)을 DB에서 바로 읽는다. 없는 회원이면 빈 값이다.
// 같은 요청에서 먼저 읽어 둔 회원 엔티티(요청 영속성 컨텍스트)를 쓰지 않으므로, 요청 중에 회수된 역할도 본다 (#865 리뷰)
public interface GetCurrentMemberRoleUseCase {

	Optional<String> currentRole(Long memberId);

}
