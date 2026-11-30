package com.pawmento.media.application.port.in;

public record ChangeMediaLocationConsentCommand(Long memberId, Long petId, Long assetId) {}
