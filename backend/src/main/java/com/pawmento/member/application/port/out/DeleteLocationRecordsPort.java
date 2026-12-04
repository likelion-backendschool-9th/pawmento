package com.pawmento.member.application.port.out;

// 위치정보 동의를 철회하면 그 회원이 남긴 위치 기록을 지운다. 철회 트랜잭션 안에서만 부를 수 있다 (#506-S16, Q3)
public interface DeleteLocationRecordsPort {

	// 그 회원이 한 산책과 좌표를 반려동물과 상관없이 모두 지운다. 다이어리 위치는 #596에서 정한다
	void deleteWrittenBy(Long memberId);

}
