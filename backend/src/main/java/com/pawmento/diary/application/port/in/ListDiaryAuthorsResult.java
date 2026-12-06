package com.pawmento.diary.application.port.in;

import java.util.List;

// 그 구간에 일기를 저장한 작성자 회원 id다. 중복 없이 오름차순이다 (#802-S1)
public record ListDiaryAuthorsResult(List<Long> memberIds) {
  public ListDiaryAuthorsResult {
    memberIds = List.copyOf(memberIds);
  }
}
