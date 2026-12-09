package com.pawmento.family.application.service;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.family.application.port.in.CheckInviteCodeQuery;
import com.pawmento.family.application.port.in.CheckInviteCodeUseCase;
import com.pawmento.family.application.port.out.LoadPetInviteCodePort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CheckInviteCodeService implements CheckInviteCodeUseCase {

    private final LoadPetInviteCodePort loadPetInviteCodePort;

    private final InviteCodes inviteCodes;

    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public long remainingValidityMs(CheckInviteCodeQuery query) {
        return loadPetInviteCodePort.loadByCodeHash(inviteCodes.hash(query.code()))
                .filter(code -> code.getPetId().equals(query.petId())
                        && code.getIssuerMemberId().equals(query.memberId()))
                .map(code -> code.remainingValidityMs(clock.instant()))
                .orElse(0L);
    }

}
