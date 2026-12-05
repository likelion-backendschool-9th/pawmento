package com.pawmento.garden.domain;

import java.time.LocalDate;

// 정원 나비 모달에 보여 줄 기억 하나의 최소 미리보기다. 본문은 앞부분만 담는다 (#692-R4)
public record GardenMemory(
    GardenMemoryType type,
    Long id,
    String mode,
    String title,
    String excerpt,
    String authorName,
    LocalDate date,
    Long thumbnailAssetId,
    boolean hasAudio) {
  public static final int EXCERPT_LENGTH = 120;

  public static GardenMemory of(
      GardenMemoryType type,
      Long id,
      String mode,
      String title,
      String content,
      String authorName,
      LocalDate date,
      Long thumbnailAssetId,
      boolean hasAudio) {
    return new GardenMemory(
        type, id, mode, title, excerpt(content), authorName, date, thumbnailAssetId, hasAudio);
  }

  // 글자(코드 포인트) 120개까지 담고, 넘으면 자른 뒤 …를 붙인다
  static String excerpt(String content) {
    if (content == null) return null;
    if (content.codePointCount(0, content.length()) <= EXCERPT_LENGTH) return content;
    return content.substring(0, content.offsetByCodePoints(0, EXCERPT_LENGTH)) + "…";
  }
}
