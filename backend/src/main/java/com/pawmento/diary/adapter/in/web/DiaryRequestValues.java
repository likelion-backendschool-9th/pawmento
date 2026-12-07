package com.pawmento.diary.adapter.in.web;

import com.pawmento.diary.adapter.in.web.exception.InvalidDiaryRequestException;

// 경로 변수 검사와 요청 record의 검증 문구. 요청 본문은 각 Request record의 Bean Validation이 본다 (#675)
final class DiaryRequestValues {
  // InvalidDiaryRequestException과 같은 문구
  static final String MESSAGE = "일기 요청 형식을 확인해 주세요.";

  private DiaryRequestValues() {}

  static void id(Long id) {
    if (id == null || id <= 0) throw new InvalidDiaryRequestException();
  }
}
