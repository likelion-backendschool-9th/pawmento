package com.pawmento.member.application.port.out;

import java.util.Optional;

import com.pawmento.member.domain.MemberRole;

public interface LoadCurrentMemberRolePort {

	// 엔티티가 아니라 역할 값만 읽어 영속성 컨텍스트에 있는 회원과 상관없이 DB 값을 돌려준다
	Optional<MemberRole> loadCurrentRole(Long memberId);

}
