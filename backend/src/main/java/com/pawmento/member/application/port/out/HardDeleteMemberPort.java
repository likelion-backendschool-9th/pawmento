package com.pawmento.member.application.port.out;

// 회원과 그 회원에 매인 행(복구 토큰, 소셜 계정)을 지운다. 다른 도메인의 기록은 지우지 않는다 (#155-R6)
public interface HardDeleteMemberPort {
	void hardDelete(Long memberId);
}
