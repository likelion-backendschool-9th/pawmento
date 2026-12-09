package com.pawmento.member.application.port.in;

import java.time.Instant;

// 회원 본인과 쓰기 확인에 알려 주는 지금 정지 (#1017-R3·R7)
public record ActiveMemberSuspension(Instant endsAt, String reason) {
}
