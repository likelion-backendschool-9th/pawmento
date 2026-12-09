package com.pawmento.member.application.port.out;

import java.time.Instant;

// 정지 안내 메일 (#1017-R7). 보내지 못해도 예외 대신 결과를 돌려준다. 정지는 되돌리지 않는다
public interface SendSuspensionMailPort {

	enum Outcome {
		// 메일 서버가 받았다
		SENT,
		// 메일 서버가 받지 않은 것을 확인했다(연결하지 못했거나 거절 응답을 받았다). 다시 보내도 같은 메일이 두 통 가지 않는다
		REJECTED,
		// 메일 서버가 받았는지 모른다. 예를 들어 서버가 받은 뒤 마지막 응답만 잃었을 수 있다 (PR #1040 리뷰, RFC 5321 §4.5.3.2.6)
		UNKNOWN
	}

	Outcome send(String email, Instant endsAt, String reason);
}
