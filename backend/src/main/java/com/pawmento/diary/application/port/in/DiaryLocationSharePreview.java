package com.pawmento.diary.application.port.in;

import java.util.List;

public record DiaryLocationSharePreview(String token, List<Recipient> recipients) {
  public record Recipient(Long memberId, String nickname, String tag) {}
}
