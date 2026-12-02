package com.pawmento.member.application.port.out;

import java.time.Instant;

// 회원과 그 회원에 매인 행(복구 토큰, 소셜 계정)을 지운다. 다른 도메인의 기록은 지우지 않는다 (#155-R6)
// 소셜 계정은 지우기 전에 연결 끊기 대상으로 옮겨 적는다. 끊기는 커밋 뒤에 한다 (#155-S14)
public interface HardDeleteMemberPort {
	void hardDelete(Long memberId, Instant now);
}
