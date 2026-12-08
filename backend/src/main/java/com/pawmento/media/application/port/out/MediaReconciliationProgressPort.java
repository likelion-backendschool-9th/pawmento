package com.pawmento.media.application.port.out;

import java.util.List;

public interface MediaReconciliationProgressPort {
  record Cursor(long afterId, long revision) {}

  Cursor load();

  List<Long> assetIdsAfter(long afterId, int limit);

  void advance(Cursor expected, long afterId);
}
