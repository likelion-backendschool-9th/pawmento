package com.pawmento.postcard.adapter.in.web;

import com.pawmento.global.web.StrictJson;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import tools.jackson.databind.annotation.JsonDeserialize;

// 요청마다 제3자 제공과 국외 이전에 따로 동의받고 만 18세 이상인지 확인한다.
record RequestPostcardRequest(
    @NotNull(message = "엽서로 만들 기록을 골라 주세요.") @Valid Source source,
    @Size(max = 200, message = "설명은 200자까지 쓸 수 있어요.") String note,
    @NotNull(message = "개인정보 제3자 제공에 동의해 주세요.")
        @AssertTrue(message = "개인정보 제3자 제공에 동의해 주세요.")
        @JsonDeserialize(using = JsonBooleanOnly.class)
        Boolean thirdPartyConsent,
    @NotNull(message = "개인정보 국외 이전에 동의해 주세요.")
        @AssertTrue(message = "개인정보 국외 이전에 동의해 주세요.")
        @JsonDeserialize(using = JsonBooleanOnly.class)
        Boolean overseasTransferConsent,
    @NotNull(message = "만 18세 이상인지 확인해 주세요.")
        @AssertTrue(message = "만 18세 이상인지 확인해 주세요.")
        @JsonDeserialize(using = JsonBooleanOnly.class)
        Boolean adultConfirmed,
    @NotNull(message = "엽서 동의 버전을 보내 주세요.")
        @JsonDeserialize(using = StrictJson.class)
        Integer consentVersion) {
  record Source(
      @NotNull(message = "엽서로 만들 수 없는 원본이에요.")
          @Pattern(regexp = "DIARY|QUESTION_ANSWER", message = "엽서로 만들 수 없는 원본이에요.")
          String kind,
      @NotNull(message = "엽서로 만들 기록을 골라 주세요.") @Positive(message = "기록 ID가 올바르지 않아요.")
          Long id) {}
}
