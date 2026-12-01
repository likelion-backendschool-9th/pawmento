package com.pawmento.member.application.port.out;

import java.util.Optional;

import com.pawmento.member.domain.Member;

// 지우기 전에 회원 행을 잠그고 읽는다. 복구 요청과 서로 기다린다 (#155-S18)
public interface LockMemberForHardDeletePort {
	Optional<Member> lockForHardDelete(Long memberId);
}
