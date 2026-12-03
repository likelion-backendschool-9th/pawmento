package com.pawmento.pet.application.port.out;

import java.util.Optional;

// 하드 삭제가 반려동물 행을 잠그고 지운다. 도메인으로 되살리지 않고, 지우는 데 필요한 값만 읽는다
public interface PurgePetPort {

	Optional<Target> lockForPurge(Long petId);

	void delete(Long petId);

	// 잠근 행에서 읽은 소유자와 프로필 사진. 사진이 없으면 profilePhotoAssetId는 null이다
	record Target(Long ownerMemberId, Long profilePhotoAssetId) {
	}

}
