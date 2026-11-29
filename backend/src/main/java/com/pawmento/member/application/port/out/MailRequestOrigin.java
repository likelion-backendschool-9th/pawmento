package com.pawmento.member.application.port.out;

import java.time.Instant;

public record MailRequestOrigin(Instant requestedAt, String userAgent) {
    
}
