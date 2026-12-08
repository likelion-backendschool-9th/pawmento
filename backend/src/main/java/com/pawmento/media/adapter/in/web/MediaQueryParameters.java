package com.pawmento.media.adapter.in.web;

import com.pawmento.global.web.RawQuery;
import com.pawmento.media.adapter.in.web.exception.InvalidMediaRequestException;
import java.util.Set;

// HTTP headers and multipart fields must never supply the required query value.
// petId가 없으면 null이다. 쓸 수 있는지는 자산의 용도가 정한다 (#361-S8, #361-S9)
public record MediaQueryParameters(Long petId) {
  // Never call getParameter*: containers may parse multipart when those methods are used.
  static MediaQueryParameters fromQuery(String query) {
    String value = RawQuery.parse(query, Set.of("petId"), (key, problem) -> invalid()).get("petId");
    // 커뮤니티 이미지와 등록 전 프로필 사진은 petId를 생략한다 (#361-S8, #627-S2).
    if (value == null) return new MediaQueryParameters(null);
    if (!value.matches("[0-9]+")) throw invalid();
    try {
      long id = Long.parseLong(value);
      if (id <= 0) throw invalid();
      return new MediaQueryParameters(id);
    } catch (NumberFormatException e) {
      throw invalid();
    }
  }

  private static InvalidMediaRequestException invalid() {
    return new InvalidMediaRequestException(InvalidMediaRequestException.Reason.INVALID_PET_QUERY);
  }
}
