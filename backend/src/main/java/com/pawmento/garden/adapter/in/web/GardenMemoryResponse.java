package com.pawmento.garden.adapter.in.web;

import com.pawmento.garden.application.port.in.GetRandomGardenMemoryResult;
import java.time.LocalDate;

public record GardenMemoryResponse(int candidates, Memory memory) {
  public record Memory(
      String type,
      Long id,
      String mode,
      String title,
      String excerpt,
      String authorName,
      LocalDate date,
      String thumbnailUrl,
      boolean hasAudio) {}

  static GardenMemoryResponse from(Long petId, GetRandomGardenMemoryResult r) {
    var m = r.memory();
    if (m == null) return new GardenMemoryResponse(r.candidates(), null);
    return new GardenMemoryResponse(
        r.candidates(),
        new Memory(
            m.type(),
            m.id(),
            m.mode(),
            m.title(),
            m.excerpt(),
            m.authorName(),
            m.date(),
            thumbnail(petId, m.type(), m.id(), m.thumbnailAssetId()),
            m.hasAudio()));
  }

  // 각 도메인 상세의 첨부 thumbnailUrl과 같은 인증 경로다(DiaryEntryResponse, QuestionAnswerResponse)
  private static String thumbnail(Long petId, String type, Long id, Long asset) {
    if (asset == null) return null;
    String parent = type.equals("DIARY") ? "/api/v1/diaries/" : "/api/v1/questions/answers/";
    return parent + id + "/attachments/" + asset + "/thumbnail?petId=" + petId;
  }
}
