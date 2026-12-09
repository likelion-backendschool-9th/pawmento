package com.pawmento.family.adapter.in.web;

import java.time.Duration;
import java.time.Instant;

import com.pawmento.family.application.port.in.IssueInviteCodeResult;

public record InviteCodeResponse(String code, Instant expiresAt, long remainingValidityMs) {

    static InviteCodeResponse from(IssueInviteCodeResult result, Instant now) {
        long remainingValidityMs = Math.max(0, Duration.between(now, result.expiresAt()).toMillis());
        return new InviteCodeResponse(result.code(), result.expiresAt(), remainingValidityMs);
    }

}
