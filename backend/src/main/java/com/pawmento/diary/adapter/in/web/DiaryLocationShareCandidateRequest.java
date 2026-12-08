package com.pawmento.diary.adapter.in.web;

import com.pawmento.diary.application.port.in.DiaryLocationShareCandidate;
import com.pawmento.global.web.RejectUnknownJsonKeys;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import tools.jackson.databind.annotation.JsonDeserialize;

@RejectUnknownJsonKeys
record DiaryLocationShareCandidateRequest(
    @NotNull @Positive @JsonDeserialize(using = StrictJson.class) Long sourceAssetId,
    @NotNull @JsonDeserialize(using = StrictJson.class) Double latitude,
    @NotNull @JsonDeserialize(using = StrictJson.class) Double longitude) {
  DiaryLocationShareCandidate candidate() {
    return new DiaryLocationShareCandidate(sourceAssetId, latitude, longitude);
  }
}
