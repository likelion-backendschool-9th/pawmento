package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.DiaryLocationSharePreview.Recipient;
import java.util.List;

final class DiaryLocationShareNotice {
  static final String VERSION = "diary-family-location-v1";

  private DiaryLocationShareNotice() {}

  static String roster(List<Recipient> recipients) {
    return recipients.stream().map(Recipient::memberId).sorted().toList().toString();
  }
}
