package com.pawmento.diary.adapter.in.web;

import com.pawmento.diary.application.port.in.DiaryLocationSharePreview;
import java.util.List;

record DiaryLocationShareResponse(String token, List<Recipient> recipients) {
  record Recipient(Long memberId, String nickname, String tag) {}

  static DiaryLocationShareResponse from(DiaryLocationSharePreview preview) {
    return new DiaryLocationShareResponse(preview.token(), preview.recipients().stream()
        .map(r -> new Recipient(r.memberId(), r.nickname(), r.tag())).toList());
  }
}
