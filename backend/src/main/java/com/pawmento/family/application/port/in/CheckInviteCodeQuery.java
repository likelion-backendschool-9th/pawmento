package com.pawmento.family.application.port.in;

public record CheckInviteCodeQuery(Long memberId, Long petId, String code) {
}
