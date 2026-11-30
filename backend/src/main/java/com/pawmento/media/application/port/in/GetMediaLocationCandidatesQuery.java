package com.pawmento.media.application.port.in;

import java.util.List;

/** previous는 부모 도메인이 권한 확인 후 DB에서 읽은 실제 첨부다. */
public record GetMediaLocationCandidatesQuery(
    Long memberId, Long petId, List<Long> previous, List<Long> requested) {
  public GetMediaLocationCandidatesQuery {
    previous = List.copyOf(previous);
    requested = List.copyOf(requested);
  }
}
