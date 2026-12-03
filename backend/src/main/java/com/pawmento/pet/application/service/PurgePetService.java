package com.pawmento.pet.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.pet.application.port.in.PurgePetUseCase;
import com.pawmento.pet.application.port.out.PetProfilePhotoMediaPort;
import com.pawmento.pet.application.port.out.PurgePetPort;

import lombok.RequiredArgsConstructor;

// DeletePetService와 같은 순서(행 잠금 → 사진 참조 잠금 → 행 삭제 → 참조 해제)로 지운다.
// 소유자·남은 기록을 확인하지 않는다. 다이어리·질문 답변·엽서가 남아 있으면 외래 키가 막아 하드 삭제 전체가 되돌아가지만,
// 산책·좌표와 질문 배정·진행 위치는 막지 못한다. 앞선 정리는 부르는 쪽(member 하드 삭제)이 #155-S20에서 확인한다
@Service
@RequiredArgsConstructor
public class PurgePetService implements PurgePetUseCase {

	private final PurgePetPort purge;
	private final PetProfilePhotoMediaPort media;

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void delete(Long petId) {
		var found = purge.lockForPurge(petId);
		if (found.isEmpty()) {
			return;
		}
		var target = found.get();
		if (target.profilePhotoAssetId() == null) {
			purge.delete(petId);
			return;
		}

		// 이미 연결된 사진이라 media는 올린 사람을 확인하지 않는다. 기록상 맞는 소유자를 넘긴다
		List<Long> previous = List.of(target.profilePhotoAssetId());
		media.lock(target.ownerMemberId(), petId, previous, List.of());
		purge.delete(petId);
		media.changeReferences(target.ownerMemberId(), petId, previous, List.of());
	}

}
