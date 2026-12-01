package com.pawmento.member.application.port.out;

// 그 회원이 아직 소유한 반려동물이 있는가. 가족이 없어 넘기지 못한 반려동물이다 (#155-S5)
public interface CheckOwnedPetsPort {
	boolean ownsPets(Long memberId);
}
