package com.pawmento.family.application.port.out;

// 반려동물의 소유주를 바꾼다. 받는 사람에게 같은 태그가 있으면 pet이 새 태그를 뽑는다
public interface ChangePetOwnerPort {
	void changeOwner(Long petId, Long currentOwnerId, Long newOwnerId);
}
