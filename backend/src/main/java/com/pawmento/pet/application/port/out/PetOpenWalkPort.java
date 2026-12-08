package com.pawmento.pet.application.port.out;

// 지도(map)가 어댑터로 연결한다. 반려동물 산책 잠금을 잡고 진행 중인 산책이 있는지 알려 준다 (#979-R2)
public interface PetOpenWalkPort {

	boolean lockAndHasOpenWalk(Long petId);

}
