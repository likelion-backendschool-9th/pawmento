package com.pawmento.map.domain.exception;

import com.pawmento.global.exception.StateConflictException;

// 기억의 정원 반려동물로는 산책을 새로 기록하지 않는다. 일반 모드 때 남긴 산책의 조회·끝내기·삭제는 막지 않는다 (#979-S7)
public class GardenPetWalkException extends StateConflictException {

	public GardenPetWalkException() {
		super("기억의 정원에서는 산책을 기록하지 않아요.");
	}

}
