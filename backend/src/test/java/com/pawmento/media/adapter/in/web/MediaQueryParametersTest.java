package com.pawmento.media.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pawmento.media.adapter.in.web.exception.InvalidMediaRequestException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MediaQueryParametersTest {
  @Test
  @DisplayName("#141 미지원 키는 건너뛰고 petId는 부호 없는 십진수 하나만 받는다")
  void acceptsOnlyUnsignedPetId() {
    assertThat(MediaQueryParameters.fromQuery("%zz=%FF&petId=5").petId()).isEqualTo(5L);
    assertThat(MediaQueryParameters.fromQuery("ignored=%FF").petId()).isNull();
    for (String query : List.of("petId=%2B5", "petId=%FF", "petId=5&%70etId=5")) {
      assertThatThrownBy(() -> MediaQueryParameters.fromQuery(query))
          .isInstanceOf(InvalidMediaRequestException.class);
    }
  }
}
