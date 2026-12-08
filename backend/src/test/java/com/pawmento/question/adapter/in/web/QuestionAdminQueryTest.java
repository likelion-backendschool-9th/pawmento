package com.pawmento.question.adapter.in.web;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.question.adapter.in.web.exception.InvalidQuestionRequestException;
import com.pawmento.question.domain.QuestionFilter;
import com.pawmento.question.domain.exception.InvalidQuestionFilterException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class QuestionAdminQueryTest {
  @Test
  @DisplayName("#31-S23 잘못된 목록 쿼리와 직접 생성한 필터를 각 계층의 입력 예외로 거부한다")
  void validatesQueriesAndDirectFilters() {
    for (String query : new String[]{"q=" + "x".repeat(301), "q=%00", "q=a%00b",
        "size=0", "size=101", "page=-1", "page=2147483648"}) {
      assertThatThrownBy(() -> QuestionQueryParameters.admin(1L, query))
          .as("input=%s", query).isInstanceOf(InvalidQuestionRequestException.class);
    }
    assertThat(QuestionQueryParameters.admin(1L, "q=" + "x".repeat(300)).filter().search()).hasSize(300);
    assertThat(QuestionQueryParameters.admin(1L, "q=&%zz=ignored").filter().search()).isEmpty();
    assertThat(QuestionQueryParameters.admin(1L, "q=+++").filter().search()).isEmpty();
    for (String query : new String[]{"mode=", "mode=OTHER", "enabled=", "enabled=TRUE",
        "page=", "q", "q=a&q=b", "q=%", "q=%GG", "q=%E3%81", "q=abc%00def"}) {
      assertThatThrownBy(() -> QuestionQueryParameters.admin(1L, query))
          .as("input=%s", query).isInstanceOf(InvalidQuestionRequestException.class);
    }
    assertThatThrownBy(() -> new QuestionFilter(null, null, "\0", 0, 20))
        .isInstanceOf(InvalidQuestionFilterException.class);
    assertThatThrownBy(() -> new QuestionFilter(null, null, "x".repeat(301), 0, 20))
        .isInstanceOf(InvalidQuestionFilterException.class);
    assertThatThrownBy(() -> new QuestionFilter(null, null, "", 0, 101))
        .isInstanceOf(InvalidQuestionFilterException.class);
  }
}
