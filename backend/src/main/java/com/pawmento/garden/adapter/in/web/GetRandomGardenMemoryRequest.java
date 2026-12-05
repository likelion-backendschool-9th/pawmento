package com.pawmento.garden.adapter.in.web;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

// 정원 무작위 기억 조회 조건. 쿼리 문자열(?petId=&excludeType=&excludeId=)로 받는다
record GetRandomGardenMemoryRequest(
    @NotNull(message = "반려동물을 선택해 주세요.")
        @Positive(message = "petId는 1 이상으로 보내 주세요.")
        Long petId,
    @Pattern(regexp = "DIARY|QUESTION_ANSWER", message = "excludeType은 DIARY나 QUESTION_ANSWER로 보내 주세요.")
        String excludeType,
    @Positive(message = "excludeId는 1 이상으로 보내 주세요.") Long excludeId) {

  @AssertTrue(message = "excludeType과 excludeId는 함께 보내 주세요.")
  boolean isExcludeComplete() {
    return (excludeType == null) == (excludeId == null);
  }
}
