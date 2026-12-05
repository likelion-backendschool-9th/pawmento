package com.pawmento.map.application.service;

import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.port.in.ListMapPinsQuery;
import com.pawmento.map.application.port.out.CheckMapPinReadAccessPort;
import com.pawmento.map.application.port.out.LoadMapPinsPort;
import com.pawmento.map.domain.DiaryLocation;
import com.pawmento.map.domain.MapArea;

import lombok.RequiredArgsConstructor;

// 핀 조회의 읽기 부분. 접근 확인과 핀 읽기를 같은 읽기 트랜잭션에서 하고, 가족 위치 확인자료는 이 트랜잭션이 끝난 뒤
// 서비스가 남긴다 (#510-S6)
@Component
@RequiredArgsConstructor
class MapPinReader {

	private final LoadMapPinsPort loadMapPinsPort;

	private final CheckMapPinReadAccessPort access;

	// createdBy가 null이면 가족 모두의 핀을, 아니면 그 회원의 핀만 읽는다
	@Transactional(readOnly = true)
	List<DiaryLocation> load(ListMapPinsQuery query, MapArea area, Long createdBy, int limit) {
		access.requireAccess(query.memberId(), query.petId());
		return loadMapPinsPort.loadInArea(query.petId(), createdBy, area, limit);
	}

}
