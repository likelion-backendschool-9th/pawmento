package com.pawmento.family.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;

import com.pawmento.family.application.exception.AlreadyFamilyException;
import com.pawmento.family.application.exception.FamilyAccessDeniedException;
import com.pawmento.family.application.exception.InviteCodeNotFoundException;
import com.pawmento.family.application.port.in.JoinFamilyResult;
import com.pawmento.family.application.port.in.JoinFamilyUseCase;
import com.pawmento.family.application.port.in.JoinFamilyCommand;
import com.pawmento.family.application.port.out.CheckMemberWithdrawnPort;
import com.pawmento.family.application.port.out.ConsumePetInviteCodePort;
import com.pawmento.family.application.port.out.LoadPetFamilyMemberPort;
import com.pawmento.family.application.port.out.LoadPetInviteCodePort;
import com.pawmento.family.application.port.out.LoadPetSummaryPort;
import com.pawmento.family.application.port.out.LockPetOwnerPort;
import com.pawmento.family.application.port.out.PetSummary;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.family.domain.PetInviteCode;

import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class JoinFamilyService implements JoinFamilyUseCase {

    private final InviteCodes inviteCodes;

    private final LoadPetInviteCodePort loadPetInviteCodePort;

    private final LockPetOwnerPort lockPetOwnerPort;

    private final LoadPetFamilyMemberPort loadPetFamilyMemberPort;

    private final ConsumePetInviteCodePort consumePetInviteCodePort;

    private final SavePetFamilyMemberPort savePetFamilyMemberPort;

    private final LoadPetSummaryPort loadPetSummaryPort;

    private final CheckMemberWithdrawnPort checkMemberWithdrawnPort;

    private final Clock clock;

    @Override
    @Transactional
    public JoinFamilyResult join(JoinFamilyCommand command) {
        // 탈퇴와 같은 순서(회원 → 반려동물)로 잠근다. 탈퇴가 먼저 잠갔으면 끝날 때까지 기다렸다가 막고,
        // 가입이 먼저 잠갔으면 탈퇴가 이 가입의 커밋을 기다렸다가 새 가족 줄까지 지운다 (#155-S21)
        if (checkMemberWithdrawnPort.lockAndCheckWithdrawn(command.memberId())) {
            throw new FamilyAccessDeniedException();
        }

        String codeHash = inviteCodes.hash(command.code());

        PetInviteCode code = loadPetInviteCodePort.loadByCodeHash(codeHash)
                .orElseThrow(InviteCodeNotFoundException::new);
        Long petId = code.getPetId();

        Long ownerId = lockPetOwnerPort.lockOwnerId(petId).orElseThrow(InviteCodeNotFoundException::new);

        // 잠금을 기다리는 사이 코드가 폐기되거나 같은 값이 다른 반려동물에 다시 발급됐을 수 있다.
        // 잠금 뒤에 다시 읽어, 처음 읽은 바로 그 행(같은 id·같은 반려동물)이고 아직 쓸 수 있는지 확인한다.
        // 이 확인이 기존 멤버십 검사보다 먼저여야 폐기된 코드가 409가 아니라 404가 된다
        Instant now = Instant.now(clock);
        loadPetInviteCodePort.loadByCodeHash(codeHash)
                .filter(current -> current.getId().equals(code.getId())
                        && current.getPetId().equals(petId)
                        && current.isUsableAt(now))
                .orElseThrow(InviteCodeNotFoundException::new);

        boolean alreadyIn = ownerId.equals(command.memberId())
                || loadPetFamilyMemberPort.existsByPetIdAndMemberId(petId, command.memberId());
        if (alreadyIn) {
            throw new AlreadyFamilyException();
        }

        if (!consumePetInviteCodePort.consume(code.getId(), now)) {
            throw new InviteCodeNotFoundException();
        }

        savePetFamilyMemberPort.save(PetFamilyMember.join(petId, command.memberId(), now));

        PetSummary pet = loadPetSummaryPort.loadSummary(petId)
                .orElseThrow(() -> new IllegalStateException("잠근 반려동물을 읽지 못했습니다: " + petId));
        return new JoinFamilyResult(petId, pet.name(), pet.tag());
    }

}