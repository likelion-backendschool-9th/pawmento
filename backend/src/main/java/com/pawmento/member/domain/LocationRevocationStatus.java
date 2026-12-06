package com.pawmento.member.domain;

// 위치 동의 전체 철회 작업의 상태 (#597, #774). NONE은 작업이 없음, PROCESSING은 파기 중, COMPLETED는 파기 끝
public enum LocationRevocationStatus {
	NONE,
	PROCESSING,
	COMPLETED
}
