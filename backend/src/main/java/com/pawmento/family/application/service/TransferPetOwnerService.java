package com.pawmento.family.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.family.application.exception.FamilyAccessDeniedException;
import com.pawmento.family.application.exception.FamilyPetNotFoundException;
import com.pawmento.family.application.exception.InvalidPetHandOverException;
import com.pawmento.family.application.port.in.TransferPetOwnerCommand;
import com.pawmento.family.application.port.in.TransferPetOwnerUseCase;
import com.pawmento.family.application.port.out.ChangePetOwnerPort;
import com.pawmento.family.application.port.out.DeletePetFamilyMemberPort;
import com.pawmento.family.application.port.out.LockPetOwnerPort;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;

import lombok.RequiredArgsConstructor;

// 소유주가 고른 가족에게 소유주를 넘긴다 (docs/family/membership.md 6절, #133-S13~S17·S20)
// 한 트랜잭션에서 반려동물 행 잠금 → 소유주 확인 → 대상 멤버십 삭제 → 소유주 변경 → 이전 소유주 멤버십 저장을 한다. 어디서 실패해도 전부 롤백된다
@Service
@RequiredArgsConstructor
public class TransferPetOwnerService implements TransferPetOwnerUseCase {

    private final LockPetOwnerPort lockPetOwnerPort;

    private final DeletePetFamilyMemberPort deletePetFamilyMemberPort;

    private final ChangePetOwnerPort changePetOwnerPort;

    private final SavePetFamilyMemberPort savePetFamilyMemberPort;

    private final Clock clock;

    @Override
    @Transactional
    public void transfer(TransferPetOwnerCommand command) {
        Long petId = command.petId();
        Long ownerId = lockPetOwnerPort.lockOwnerId(petId).orElseThrow(FamilyPetNotFoundException::new);
        // 소유주가 아니면 대상의 멤버십을 보거나 지우기 전에 거절한다 (#133-S14)
        if (!ownerId.equals(command.requesterId())) {
            throw new FamilyAccessDeniedException();
        }
        // 가족이 아닌 회원이나 자기 자신을 고르면 지울 줄이 없어 400이다 (#133-S14)
        if (!deletePetFamilyMemberPort.delete(petId, command.newOwnerId())) {
            throw new InvalidPetHandOverException();
        }
        changePetOwnerPort.changeOwner(petId, ownerId, command.newOwnerId());
        savePetFamilyMemberPort.save(PetFamilyMember.join(petId, ownerId, Instant.now(clock)));
    }
}
