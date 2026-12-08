package com.pawmento.map.application.port.in;

// 보호자가 자기 산책 기록 하나를 지운다(#967-R6). 좌표·일시정지 구간·활동(사진 포함)이 함께 지워진다
public interface DeleteWalkUseCase {

	void delete(DeleteWalkCommand command);

}
