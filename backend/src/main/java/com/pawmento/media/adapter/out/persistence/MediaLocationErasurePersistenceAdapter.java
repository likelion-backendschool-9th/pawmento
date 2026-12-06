package com.pawmento.media.adapter.out.persistence;

import com.pawmento.media.application.port.out.FindMediaLocationErasureTargetsPort;
import com.pawmento.media.application.port.out.MediaLocationErasureCandidate;
import jakarta.persistence.EntityManager;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaLocationErasurePersistenceAdapter implements FindMediaLocationErasureTargetsPort {
  private final EntityManager entityManager;
  private static final String SCOPE = " from MediaAssetJpaEntity a where a.uploaderMemberId=:memberId"
      + " and a.purpose=com.pawmento.media.domain.MediaPurpose.DIARY_ATTACHMENT"
      + " and a.mediaType=com.pawmento.media.domain.MediaType.IMAGE";

  @Override
  public long upperAssetId(Long memberId) {
    return MediaPersistenceOperations.execute(() -> entityManager
        .createQuery("select coalesce(max(a.id),0)" + SCOPE, Long.class)
        .setParameter("memberId", memberId).getSingleResult());
  }

  @Override
  public List<MediaLocationErasureCandidate> find(
      Long memberId, long afterId, long throughId, int limit) {
    // 동의가 없거나 이미 삭제된 사진도 출처 추적 대상이다. 다른 작성자의 AUTO 연결에 쓰일 수 있다.
    return MediaPersistenceOperations.execute(() -> entityManager
        .createQuery("select a" + SCOPE + " and a.id>:afterId and a.id<=:throughId order by a.id",
            MediaAssetJpaEntity.class)
        .setParameter("memberId", memberId).setParameter("afterId", afterId)
        .setParameter("throughId", throughId).setMaxResults(limit).getResultList().stream()
        .map(a -> new MediaLocationErasureCandidate(
            a.getId(), a.getUploaderMemberId(), a.getVersion())).toList());
  }
}
