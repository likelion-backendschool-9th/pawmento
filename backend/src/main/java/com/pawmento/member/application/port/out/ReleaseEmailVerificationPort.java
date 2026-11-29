package com.pawmento.member.application.port.out;

import java.time.Instant;

public interface ReleaseEmailVerificationPort {
    boolean release(Long id, String sendId, Instant now);
}
