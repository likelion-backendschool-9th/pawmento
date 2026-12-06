package com.pawmento.member.domain;

// 관리자 가입 집계용 가입 완료 상태 (#815, #751-R1).
// COMPLETED: 가입을 마쳤다. PENDING: 동의가 가입 조건이라 첫 필수 동의를 기다린다.
// UNKNOWN: 이 값이 생기기 전 회원 중 가입 당시 동의가 조건이었는지 판별할 수 없어 집계에서 뺀다
public enum SignupCompletion {
	COMPLETED,
	PENDING,
	UNKNOWN
}
