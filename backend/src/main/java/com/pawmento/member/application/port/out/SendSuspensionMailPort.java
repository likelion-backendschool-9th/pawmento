package com.pawmento.member.application.port.out;

import java.time.Instant;

// 정지 안내 메일 (#1017-R7). 보내지 못하면 예외 대신 false를 돌려준다. 정지는 되돌리지 않는다
public interface SendSuspensionMailPort {

	boolean send(String email, Instant endsAt, String reason);
}
