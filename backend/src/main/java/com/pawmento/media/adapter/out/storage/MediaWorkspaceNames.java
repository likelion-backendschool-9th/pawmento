package com.pawmento.media.adapter.out.storage;

import java.util.regex.Pattern;

// 검증 작업 폴더 이름. 새 폴더는 decode-<자산 id>-<무작위>, 자산 id를 넣기 전의 옛 폴더는 decode-<무작위>다 (#875 리뷰)
final class MediaWorkspaceNames {
  private static final Pattern LEGACY = Pattern.compile("decode-\\d+");

  private MediaWorkspaceNames() {}

  static String prefix(Long assetId) {
    return "decode-" + assetId + "-";
  }

  static boolean belongsTo(String name, Long assetId) {
    return name.startsWith(prefix(assetId));
  }

  static boolean legacy(String name) {
    return LEGACY.matcher(name).matches();
  }
}
