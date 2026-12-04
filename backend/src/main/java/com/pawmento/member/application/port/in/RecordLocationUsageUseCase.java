package com.pawmento.member.application.port.in;

// 위치정보 이용·제공사실 확인자료를 남긴다. 같은 날 같은 내용이면 한 줄만 남는다 (#510-R1·R2)
public interface RecordLocationUsageUseCase {

	// 위치를 저장하는 요청과 같은 트랜잭션에서, 위치정보 동의 확인 뒤에 부른다(산책, 다이어리 위치)
	void record(RecordLocationUsageCommand command);

	// 위치를 남에게 보여 주거나 밖으로 보내기 전에 부른다(가족 표시, 내 위치, 주소 변환).
	// 부르는 쪽이 읽기 전용 트랜잭션이어도 따로 커밋한다
	void recordBeforeProviding(RecordLocationUsageCommand command);
}
