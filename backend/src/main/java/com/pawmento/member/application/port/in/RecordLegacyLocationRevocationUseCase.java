package com.pawmento.member.application.port.in;

import java.util.UUID;

public interface RecordLegacyLocationRevocationUseCase {

	// 인증된 회원의 구 요청을 대조 대상으로 기록한다. 반환값은 철회 수락이나 파기 완료를 뜻하지 않는다.
	UUID record(Long memberId);
}
