package com.pawmento.map.application;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.map.application.exception.InvalidLocationSearchRequestException;
import com.pawmento.map.application.port.in.SearchLocationsQuery;
import com.pawmento.map.application.port.in.SearchLocationsQuery.Kind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class LocationSearchInputTest {
  @Test
  @DisplayName("#585-S1 입력은 코드 포인트 길이·문자·아이·검색 종류를 검증하고 원문을 로그 표현에 싣지 않는다")
  void validatesAndNormalizes() {
    for (Kind kind : Kind.values()) {
      var query = new SearchLocationsQuery(1L, 2L, kind, "  서울숲  12 🌳  ");
      assertThat(query.query()).isEqualTo("서울숲  12 🌳");
      assertThat(query.kind()).isEqualTo(kind);
      assertThat(query.toString()).doesNotContain("서울숲", "12", "🌳");
    }
    assertThat(new SearchLocationsQuery(1L, 2L, Kind.PLACE, "🌳".repeat(100)).query().codePointCount(0, 200)).isEqualTo(100);
    for (String value : new String[] {null, "", "   ", "a".repeat(101), "🌳".repeat(101), "\n서울숲", "서울숲\t", "a\u0000b", "a\u007fb", "a\u0085b", "\uD800", "\uDC00", "\u00A0", "\u202F", "\u200B", " \u00A0\u202F\u200B\uFEFF "}) {
      assertThatThrownBy(() -> new SearchLocationsQuery(1L, 2L, Kind.ADDRESS, value))
          .isInstanceOf(InvalidLocationSearchRequestException.class)
          .hasMessage("반려동물과 검색 종류를 확인하고 검색어는 올바른 문자로 1~100자 입력해 주세요.");
    }
    for (String separator : new String[] {"\u2028", "\u2029"}) {
      for (String value : new String[] {separator + "서울숲", "서울" + separator + "숲", "서울숲" + separator}) {
        assertThatThrownBy(() -> new SearchLocationsQuery(1L, 2L, Kind.PLACE, value))
            .isInstanceOf(InvalidLocationSearchRequestException.class);
      }
    }
    // 일반 띄어쓰기와 이모지 조합에 필요한 ZWJ는 내용이 있을 때 보존한다.
    String joinedEmoji = "공원 👨\u200D👩\u200D👧";
    assertThat(new SearchLocationsQuery(1L, 2L, Kind.PLACE, joinedEmoji).query()).isEqualTo(joinedEmoji);
    for (Long invalid : new Long[] {null, 0L, -1L}) {
      assertThatThrownBy(() -> new SearchLocationsQuery(invalid, 2L, Kind.PLACE, "서울숲")).isInstanceOf(InvalidLocationSearchRequestException.class);
      assertThatThrownBy(() -> new SearchLocationsQuery(1L, invalid, Kind.PLACE, "서울숲")).isInstanceOf(InvalidLocationSearchRequestException.class);
    }
    assertThatThrownBy(() -> new SearchLocationsQuery(1L, 2L, null, "서울숲")).isInstanceOf(InvalidLocationSearchRequestException.class);
  }
}
