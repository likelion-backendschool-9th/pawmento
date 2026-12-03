package com.pawmento.member.application.port.out;

// 소유자 말고 가족이 남아 있는 반려동물인가. 하드 삭제는 가족이 남은 반려동물을 지우지 않는다 (#155-S20, #571 리뷰)
public interface CheckPetFamilyPort {

	boolean hasFamily(Long ownerId, Long petId);

}
