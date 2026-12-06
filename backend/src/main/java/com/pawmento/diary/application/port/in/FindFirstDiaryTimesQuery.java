package com.pawmento.diary.application.port.in;

import java.util.List;

// 최초 일기 저장 시각을 알고 싶은 작성자 회원 id다. 다른 도메인에서만 찾은 작성자도 넣을 수 있다 (#802-S2)
public record FindFirstDiaryTimesQuery(List<Long> memberIds) {
  public FindFirstDiaryTimesQuery {
    memberIds = List.copyOf(memberIds);
  }
}
