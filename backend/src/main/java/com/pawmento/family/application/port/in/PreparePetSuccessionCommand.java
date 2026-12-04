package com.pawmento.family.application.port.in;

public record PreparePetSuccessionCommand(Long petId, Long previousOwnerId) {
}
