package com.pawmento.map.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.port.in.EraseRevokedWalksUseCase;
import com.pawmento.map.application.port.out.DeleteWalksPort;
import com.pawmento.map.application.port.out.LoadWalkPort;
import com.pawmento.map.application.port.out.RequireLocationConsentPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class EraseRevokedWalksService implements EraseRevokedWalksUseCase {

	private final LoadWalkPort loadWalkPort;
	private final DeleteWalksPort deleteWalksPort;
	private final RequireLocationConsentPort requireLocationConsentPort;

	@Override
	@Transactional(readOnly = true)
	public List<Long> findWrittenBy(Long memberId, long afterId, int limit) {
		return loadWalkPort.loadIdsCreatedBy(memberId, afterId, limit);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void erase(Long memberId, Long walkId) {
		// 산책 행을 먼저 잠근다. 좌표·사진 저장도 이 행을 잠그므로, 진행 중인 산책에 들어오던 저장이 끝나기를 기다렸다가
		// 그 좌표까지 지운다. 사용자 삭제(#967-S10)와 달리 진행 중인 산책도 지운다. 늦게 온 좌표는 산책이 없어 저장되지 않는다
		loadWalkPort.loadByIdForUpdate(walkId)
			.filter(walk -> walk.getCreatedBy().equals(memberId))
			.ifPresent(walk -> deleteWalksPort.deleteById(walk.getId()));
	}

	@Override
	public boolean blocksNewWalks() {
		return requireLocationConsentPort.enabled();
	}
}
