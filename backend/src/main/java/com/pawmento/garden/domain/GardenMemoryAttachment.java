package com.pawmento.garden.domain;

// 미리보기를 고를 재료인 사용 가능한 첨부 하나. type은 media의 IMAGE·AUDIO 같은 값이다
public record GardenMemoryAttachment(Long assetId, String type, boolean thumbnail) {
  static final String IMAGE = "IMAGE";
  static final String AUDIO = "AUDIO";
}
