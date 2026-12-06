package com.pawmento.media.application.port.out;

// 사진 위치 동의를 자산에 기록하기 직전에, 회원 위치 게이트 안에서 처음 읽은 동의 세대가 그대로인지 본다.
// 업로드 트랜잭션 안에서 반려동물 잠금보다 먼저 부른다. 회원 행을 커밋까지 공유 잠금해, 철회 수락이 이 업로드를 사진 파기 상한에 넣는다.
// 동의가 없으면 403, 세대가 바뀌었으면 409다 (#597 경합 3, #776)
public interface RequireUploaderLocationConsentPort {
  void requireConsent(Long memberId, long expectedRevision);
}
