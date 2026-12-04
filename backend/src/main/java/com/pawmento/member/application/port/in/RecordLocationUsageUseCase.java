package com.pawmento.member.application.port.in;

// 위치를 저장하는 요청과 같은 트랜잭션에서, 위치정보 동의 확인 뒤에 부른다(산책, 다이어리 위치).
// 같은 날 같은 내용이면 한 줄만 남는다 (#510-R1·R2)
public interface RecordLocationUsageUseCase {
	void record(RecordLocationUsageCommand command);
}
