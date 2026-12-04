package com.pawmento.media.application.port.in;

import com.pawmento.media.domain.exception.InvalidMediaException;
import java.util.List;

/**
 * 내부 전체 철회용. 호출자는 회원 게이트 안에서 상한을 확정하고 작업에 보관한다.
 * ID 상한은 회원 동의 세대 검증/쓰기 직렬화의 대체가 아니다. 새 세대로 상한을 재계산하지 않는다.
 * 위치 동의가 없거나 이미 삭제된 사진도 포함하여 연결된 타 작성자 AUTO를 찾는 데 사용한다.
 */
public interface ListMediaLocationErasureTargetsUseCase {
  long upperAssetId(Long uploaderMemberId);

  Page list(Query query);

  record Query(Long uploaderMemberId, long afterAssetId, long throughAssetId, int limit) {
    public Query {
      requireMember(uploaderMemberId);
      if (afterAssetId < 0 || throughAssetId < afterAssetId || limit < 1 || limit > 100)
        throw new InvalidMediaException(InvalidMediaException.Reason.INVALID_LOCATION_TARGET);
    }
  }

  /** 좌표·장소명·파일 경로를 작업 payload로 복사하지 않는다. */
  record Target(Long assetId, Long uploaderMemberId, long version) {
    public Target {
      requireMember(uploaderMemberId);
      if (assetId == null || assetId <= 0 || version < 0)
        throw new InvalidMediaException(InvalidMediaException.Reason.INVALID_LOCATION_TARGET);
    }
  }

  record Page(List<Target> targets, long nextAfterAssetId, boolean hasMore) {
    public Page { targets = List.copyOf(targets); }
  }

  static void requireMember(Long memberId) {
    if (memberId == null || memberId <= 0)
      throw new InvalidMediaException(InvalidMediaException.Reason.IDENTITY_REQUIRED);
  }
}
