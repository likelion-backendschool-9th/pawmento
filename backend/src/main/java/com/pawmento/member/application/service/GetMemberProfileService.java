package com.pawmento.member.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.GetMemberProfileQuery;
import com.pawmento.member.application.port.in.GetMemberProfileUseCase;
import com.pawmento.member.application.port.in.MemberProfileResult;
import com.pawmento.member.application.port.out.LoadMemberPort;

import lombok.RequiredArgsConstructor;

// 다른 회원의 피드를 열 때 닉네임#태그로 회원을 찾는다 (#361-S1, #361-S2)
@Service
@RequiredArgsConstructor
public class GetMemberProfileService implements GetMemberProfileUseCase {
	private final LoadMemberPort loadMemberPort;

	// 탈퇴 대기 회원도 없는 회원과 같이 404다. 탈퇴한 회원의 피드는 열지 않는다 (#361-S2)
	@Override
	@Transactional(readOnly = true)
	public MemberProfileResult get(GetMemberProfileQuery query) {
		return loadMemberPort.loadByNicknameAndTag(query.nickname(), query.tag())
				.filter(member -> !member.isWithdrawn())
				.map(MemberProfileResult::from)
				.orElseThrow(MemberNotFoundException::new);
	}
}
