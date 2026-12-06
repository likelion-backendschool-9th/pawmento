package com.pawmento.family.adapter.in.web;

import jakarta.validation.constraints.NotNull;

public record TransferPetOwnerRequest(
    @NotNull(message = "반려동물을 선택해 주세요.")
    Long petId,

    @NotNull(message = "소유주를 넘겨받을 가족을 선택해 주세요.")
    Long memberId) {
}
