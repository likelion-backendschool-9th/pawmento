package com.pawmento.member.application.port.in;

public interface GetMemberProfileUseCase {

	MemberProfileResult get(GetMemberProfileQuery query);

}
