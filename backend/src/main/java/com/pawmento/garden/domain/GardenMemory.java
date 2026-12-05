package com.pawmento.garden.domain;

import java.time.LocalDate;
import java.util.List;

// 정원 나비 모달에 보여 줄 기억 하나의 최소 미리보기다. 본문은 앞부분만 담고, 썸네일과 음성 유무는 두 도메인이 넘긴 사용 가능한
// 첨부에서 여기 한 곳에서 고른다 (#692-R4)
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
      List<GardenMemoryAttachment> attachments) {
    return new GardenMemory(
        type,
        id,
        mode,
        title,
        excerpt(content),
        authorName,
        date,
        thumbnail(attachments),
        attachments.stream().anyMatch(a -> GardenMemoryAttachment.AUDIO.equals(a.type())));
  }

  // 첨부 순서에서 처음 나오는 썸네일 있는 이미지다. 없으면 null이다
  static Long thumbnail(List<GardenMemoryAttachment> attachments) {
    return attachments.stream()
        .filter(a -> GardenMemoryAttachment.IMAGE.equals(a.type()) && a.thumbnail())
        .map(GardenMemoryAttachment::assetId)
        .findFirst()
        .orElse(null);
  }

  // 글자(코드 포인트) 120개까지 담고, 넘으면 자른 뒤 …를 붙인다
  static String excerpt(String content) {
    if (content == null) return null;
    if (content.codePointCount(0, content.length()) <= EXCERPT_LENGTH) return content;
    return content.substring(0, content.offsetByCodePoints(0, EXCERPT_LENGTH)) + "…";
  }
}
