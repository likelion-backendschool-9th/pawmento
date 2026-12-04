package com.pawmento.pet.application.port.in;

public record ChangePetSelectionCommand(Long memberId, Long petId, long version) {}
