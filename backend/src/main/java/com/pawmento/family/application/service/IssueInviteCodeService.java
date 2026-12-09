package com.pawmento.family.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;

import com.pawmento.family.application.exception.FamilyAccessDeniedException;
import com.pawmento.family.application.exception.FamilyPetNotFoundException;
import com.pawmento.family.application.port.in.IssueInviteCodeCommand;
import com.pawmento.family.application.port.in.IssueInviteCodeResult;
import com.pawmento.family.application.port.in.IssueInviteCodeUseCase;
import com.pawmento.family.application.port.out.DeletePetInviteCodesPort;
import com.pawmento.family.application.port.out.LockPetOwnerPort;
import com.pawmento.family.application.port.out.SavePetInviteCodePort;
import com.pawmento.family.domain.PetInviteCode;

import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class IssueInviteCodeService implements IssueInviteCodeUseCase {

    private final LockPetOwnerPort lockPetOwnerPort;

    private final SavePetInviteCodePort savePetInviteCodePort;

    private final DeletePetInviteCodesPort deletePetInviteCodesPort;

    private final InviteCodes inviteCodes;

    private final Clock clock;

    @Override
    @Transactional
    public IssueInviteCodeResult issue(IssueInviteCodeCommand command) {
        Long ownerId = lockPetOwnerPort.lockOwnerId(command.petId()).orElseThrow(FamilyPetNotFoundException::new);
        // 초대 코드는 소유주만 만든다. 가족이 만들면 누가 어떤 코드를 냈는지 헷갈린다 (#1079, 12/9 QA)
        if (!ownerId.equals(command.memberId())) {
            throw new FamilyAccessDeniedException();
        }
        Instant now = Instant.now(clock);
        // 새 코드를 만들면 예전 코드는 모두 지워, 살아 있는 코드를 늘 1개로 둔다 (#1079)
        deletePetInviteCodesPort.deleteAllForPet(command.petId());

        String code = inviteCodes.newCode();
        PetInviteCode saved = savePetInviteCodePort.save(
                PetInviteCode.issue(command.petId(), inviteCodes.hash(code), command.memberId(), now));
        return new IssueInviteCodeResult(code, saved.getExpiresAt());
    }

}
