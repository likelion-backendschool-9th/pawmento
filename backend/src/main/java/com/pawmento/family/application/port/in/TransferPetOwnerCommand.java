package com.pawmento.family.application.port.in;

// 소유주(requesterId)가 반려동물(petId)의 소유주를 가족(newOwnerId)에게 넘긴다 (#133-R6)
public record TransferPetOwnerCommand(Long requesterId, Long petId, Long newOwnerId) {
}
