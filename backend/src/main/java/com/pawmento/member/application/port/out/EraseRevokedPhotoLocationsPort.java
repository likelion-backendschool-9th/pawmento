package com.pawmento.member.application.port.out;

// 철회한 회원이 올린 다이어리 사진 중 id가 상한 이하인 것의 위치를 지운다. 그 사진을 쓴 다른 작성자의 자동 위치 일기와
// 원본 파일 정리까지 끝나야 DONE이다 (#597-S2). 상한보다 큰 사진(재동의 뒤 업로드)은 건드리지 않는다 (#775)
public interface EraseRevokedPhotoLocationsPort {

	// 사진 하나를 지울 때마다 guard를 각 트랜잭션 안에서 먼저 확인한다. false면 멈추고 PENDING이다
	LocationErasureProgress eraseUploadedBy(Long memberId, long upperAssetId, LocationRevocationGuard guard);
}
