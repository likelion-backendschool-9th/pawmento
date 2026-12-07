package com.pawmento.member.application.port.out;

// 철회한 회원이 쓴 모든 다이어리의 위치·장소명·핀을 지운다. 나간 가족의 반려동물 다이어리도 포함한다 (#597-S1·S2).
// 다시 불려도 결과가 같아야 하고, 남은 대상이나 다시 확인할 대상이 있으면 PENDING이다 (#775)
public interface EraseRevokedDiaryLocationsPort {

	LocationErasureProgress eraseWrittenBy(Long memberId);
}
