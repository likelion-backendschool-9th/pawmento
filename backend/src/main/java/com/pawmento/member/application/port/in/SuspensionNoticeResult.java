package com.pawmento.member.application.port.in;

import java.time.Instant;

// 또 보내지 못하면 mailSent는 false, noticeSentAt은 null이다 (#1017-R7)
public record SuspensionNoticeResult(boolean mailSent, Instant noticeSentAt) {
}
