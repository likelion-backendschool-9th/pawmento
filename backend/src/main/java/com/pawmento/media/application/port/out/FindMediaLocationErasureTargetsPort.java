package com.pawmento.media.application.port.out;

import java.util.List;

public interface FindMediaLocationErasureTargetsPort {
  long upperAssetId(Long uploaderMemberId);
  List<MediaLocationErasureCandidate> find(
      Long uploaderMemberId, long afterAssetId, long throughAssetId, int limit);
}
