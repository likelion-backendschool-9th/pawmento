package com.pawmento.family.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.family.application.exception.FamilyAccessDeniedException;
import com.pawmento.family.application.exception.FamilyPetNotFoundException;
import com.pawmento.family.application.exception.InvalidPetHandOverException;
import com.pawmento.family.application.port.in.TransferPetOwnerCommand;
import com.pawmento.family.application.port.in.TransferPetOwnerUseCase;
import com.pawmento.family.application.port.out.ChangePetOwnerPort;
import com.pawmento.family.application.port.out.CheckMemberWithdrawnPort;
import com.pawmento.family.application.port.out.DeletePetFamilyMemberPort;
import com.pawmento.family.application.port.out.LockPetOwnerPort;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.application.port.out.CheckMemberWithdrawnPort;
import com.pawmento.family.domain.PetFamilyMember;

import lombok.RequiredArgsConstructor;

// 소유주가 고른 가족에게 소유주를 넘긴다 (docs/family/membership.md 6절, #133-S13~S17·S20)
// 한 트랜잭션에서 두 회원 행 잠금(작은 id부터) → 반려동물 행 잠금 → 소유주·탈퇴 확인 → 대상 멤버십 삭제 → 소유주 변경 → 이전 소유주 멤버십 저장을 한다. 어디서 실패해도 전부 롤백된다
@Service
@RequiredArgsConstructor
public class TransferPetOwnerService implements TransferPetOwnerUseCase {

    private final LockPetOwnerPort lockPetOwnerPort;

    private final DeletePetFamilyMemberPort deletePetFamilyMemberPort;

	private final CheckMemberWithdrawnPort checkMemberWithdrawnPort;

    private final ChangePetOwnerPort changePetOwnerPort;

    private final SavePetFamilyMemberPort savePetFamilyMemberPort;

    private final Clock clock;

    @Override
    @Transactional
    public void transfer(TransferPetOwnerCommand command) {
        // 요청자와 받는 회원의 회원 행을 반려동물 행보다 먼저 잠근다. 탈퇴·가족 가입과 같은 순서다 (docs/member/withdrawal.md, #133-S26)
        // 이전과 탈퇴가 겹쳐 탈퇴한 회원이 소유주로 남거나, 탈퇴한 이전 소유주가 가족으로 남는 일을 막는다 (#781 리뷰)
        Set<Long> withdrawn = lockMembers(command.requesterId(), command.newOwnerId());
        Long petId = command.petId();
        Long ownerId = lockPetOwnerPort.lockOwnerId(petId).orElseThrow(FamilyPetNotFoundException::new);
        // 소유주가 아니면 대상의 멤버십을 보거나 지우기 전에 거절한다 (#133-S14). 탈퇴한 요청자도 같다
        if (!ownerId.equals(command.requesterId()) || withdrawn.contains(command.requesterId())) {
            throw new FamilyAccessDeniedException();
        }
        // 탈퇴한 회원에게는 넘기지 않는다 (#133-S26)
        if (withdrawn.contains(command.newOwnerId())) {
            throw new InvalidPetHandOverException();
        }
        // 가족이 아닌 회원이나 자기 자신을 고르면 지울 줄이 없어 400이다 (#133-S14)
        if (!deletePetFamilyMemberPort.delete(petId, command.newOwnerId())) {
            throw new InvalidPetHandOverException();
        }
        changePetOwnerPort.changeOwner(petId, ownerId, command.newOwnerId());
        savePetFamilyMemberPort.save(PetFamilyMember.join(petId, ownerId, Instant.now(clock)));
    }

    // 두 회원 행을 작은 id부터 잠그고 탈퇴한 회원 id를 모은다. 같은 회원이면 한 번만 잠근다.
    // 두 이전이 같은 두 회원을 반대 순서로 잠가 서로 기다리는 일을 막는다
    private Set<Long> lockMembers(Long requesterId, Long newOwnerId) {
        Set<Long> withdrawn = new HashSet<>();
        for (Long memberId : new TreeSet<>(List.of(requesterId, newOwnerId))) {
            if (checkMemberWithdrawnPort.lockAndCheckWithdrawn(memberId)) {
                withdrawn.add(memberId);
            }
        }
        return withdrawn;
    }
}
