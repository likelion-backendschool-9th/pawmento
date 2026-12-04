package com.pawmento.media.application.port.in;

public record AttachPetRegistrationMediaCommand(Long memberId, Long assetId, Long petId) {}
