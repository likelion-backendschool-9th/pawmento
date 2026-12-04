package com.pawmento.media.application.port.out;

import com.pawmento.media.application.port.in.ListMediaLocationErasureTargetsUseCase.Target;
import java.util.List;

public interface FindMediaLocationErasureTargetsPort {
  long upperAssetId(Long uploaderMemberId);
  List<Target> find(Long uploaderMemberId, long afterAssetId, long throughAssetId, int limit);
}
