package com.pawmento.map.application.port.out;

// 하드 삭제가 산책을 지운다. 좌표가 산책을 가리키므로 좌표 → 산책 순서로 지운다 (#155-R6)
public interface DeleteWalksPort {

	void deleteWrittenBy(Long memberId);

	void deleteOfPet(Long petId);

	// 산책 하나를 지운다. 부르는 쪽이 산책 행을 이미 잠갔다(#967-R6)
	void deleteById(Long walkId);

}
