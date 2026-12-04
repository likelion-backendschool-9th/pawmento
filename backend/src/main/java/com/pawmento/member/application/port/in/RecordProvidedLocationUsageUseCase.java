package com.pawmento.member.application.port.in;

import java.util.List;

// 위치를 남에게 보여 주거나 밖으로 보내기 전에, 한 응답의 확인자료를 한 번에 따로 커밋해 남긴다(가족 표시, 내 위치, 주소 변환).
// 조회 트랜잭션이 끝난 뒤에 부른다. 읽기 전용 트랜잭션 안에서 부르면 커넥션을 하나 더 쥐게 된다 (#510-R1, #667 리뷰)
public interface RecordProvidedLocationUsageUseCase {
	void recordProvided(List<RecordLocationUsageCommand> commands);
}
