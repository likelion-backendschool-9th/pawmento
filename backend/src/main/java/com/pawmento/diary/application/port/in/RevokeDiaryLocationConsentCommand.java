package com.pawmento.diary.application.port.in;

public record RevokeDiaryLocationConsentCommand(Long memberId, Long petId, Long assetId) {}
