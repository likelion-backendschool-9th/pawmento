package com.pawmento.global.security;

import java.util.OptionalInt;

// 토큰을 검증할 때 회원의 현재 토큰 세대를 읽는다. 회원 저장소를 아는 member가 구현한다 (#155-S2)
public interface AuthVersionReader {

	// 없는 회원이면 비어 있다
	OptionalInt currentAuthVersion(Long memberId);

}