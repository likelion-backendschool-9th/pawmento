package com.pawmento.member.application.port.out;

import java.time.Instant;

import com.pawmento.member.domain.AuthProvider;

// 연결 요청을 확인하면서 지운다 (#109-R4). 조건이 모두 맞는 행을 한 문장으로 지우고, 지웠으면 true다.
// 같은 요청이 동시에 와도 하나만 true다. 제공자를 부르기 전에 자기 트랜잭션으로 커밋한다
public interface ConsumeSocialLinkStatePort {

	boolean consume(String stateHash, String browserHash, Long memberId, AuthProvider provider, Instant now);
}
