package com.pawmento.admin.application.port.in;

import java.time.Instant;

public record SuspensionNoticeResult(boolean mailSent, Instant noticeSentAt) {
}
