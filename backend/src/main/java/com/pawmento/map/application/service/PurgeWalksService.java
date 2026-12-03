package com.pawmento.map.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.port.in.PurgeWalksUseCase;
import com.pawmento.map.application.port.out.DeleteWalksPort;

import lombok.RequiredArgsConstructor;

// 탈퇴한 회원은 토큰이 막혀 좌표를 더할 수 없고, 가족 없는 반려동물은 산책을 시작할 사람이 없어
// 지우는 동안 새 산책·좌표가 생기지 않는다. 그래서 반려동물 산책 잠금(LockPetWalksPort)은 걸지 않는다
@Service
@RequiredArgsConstructor
public class PurgeWalksService implements PurgeWalksUseCase {

	private final DeleteWalksPort deleteWalksPort;

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void deleteWrittenBy(Long memberId) {
		deleteWalksPort.deleteWrittenBy(memberId);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void deleteOfPet(Long petId) {
		deleteWalksPort.deleteOfPet(petId);
	}

}
