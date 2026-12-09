package com.pawmento.family.application.port.in;

public interface CheckInviteCodeUseCase {

    long remainingValidityMs(CheckInviteCodeQuery query);

}
