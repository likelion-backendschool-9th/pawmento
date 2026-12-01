package com.pawmento.family.application.port.out;

import java.util.List;

// 그 회원이 소유주인 반려동물 id. 소유는 pet이 안다
public interface ListOwnedPetIdsPort {
	List<Long> listOwnedPetIds(Long memberId);
}
