package com.pawmento.admin.adapter.in.web;

// 회원 ID·정지 ID는 JSON 십진 문자열로 받는다. 앞자리 0, 0과 음수는 정규식에서 거절한다.
// 19자리는 정규식을 지나도 Long 최댓값(9223372036854775807)을 넘을 수 있어 따로 본다 (#665-R1과 같음)
final class DecimalIds {
  static final String PATTERN = "[1-9][0-9]{0,18}";

  private DecimalIds() {
  }

  static boolean inRange(String id) {
    if (id == null || id.length() < 19) return true;
    return id.compareTo(String.valueOf(Long.MAX_VALUE)) <= 0;
  }

  // 앞뒤 공백을 뺀 1~500자 (#1017-R1·R2)
  static boolean reasonLength(String reason) {
    if (reason == null) return true;
    int length = reason.strip().length();
    return length >= 1 && length <= 500;
  }
}
