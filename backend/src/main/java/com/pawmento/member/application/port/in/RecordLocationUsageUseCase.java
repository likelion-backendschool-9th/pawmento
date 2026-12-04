package com.pawmento.member.application.port.in;

// 위치를 쓰거나 남에게 보여 준 요청과 같은 트랜잭션에서 부른다 (#510-R1·R2)
public interface RecordLocationUsageUseCase {
	void record(RecordLocationUsageCommand command);
}
