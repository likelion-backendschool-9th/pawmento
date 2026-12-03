package com.pawmento.map.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.port.in.PurgeWalksUseCase;
import com.pawmento.map.application.port.out.DeleteWalksPort;

import lombok.RequiredArgsConstructor;

// 탈퇴한 회원은 토큰이 막혀 새 요청을 보낼 수 없다. 이미 인증을 통과한 좌표 저장이 남아 있을 수 있어
// 어댑터가 산책 행을 먼저 잠근 뒤 지운다. 반려동물 산책 잠금(LockPetWalksPort)은 잡지 않는다 (#544 리뷰)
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
