package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.AdminMemberResult;
import com.pawmento.member.application.port.in.FindMemberForAdminQuery;
import com.pawmento.member.application.port.in.FindMemberForAdminUseCase;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// 관리자 회원 기본 조회 (#665, #883). 탈퇴 회원도 돌려주는 기존 조회로 읽고, 보관 기한은 조회 시점에 직접 본다.
// 동의 거절 탈퇴는 탈퇴 시각이 지금−30일로 저장돼 처음부터 빠지고, 기한이 지난 회원은 하드 삭제 전이라도 빠진다
@Service
@RequiredArgsConstructor
public class FindMemberForAdminService implements FindMemberForAdminUseCase {

	private final LoadMemberPort loadMemberPort;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public Optional<AdminMemberResult> find(FindMemberForAdminQuery query) {
		Optional<Member> found = query.memberId() != null
				? loadMemberPort.loadById(query.memberId())
				: loadMemberPort.loadByNicknameAndTag(query.nickname(), query.tag());
		Instant now = Instant.now(clock);
		return found.filter(member -> !member.isWithdrawn() || member.isRestorableAt(now))
			.map(AdminMemberResult::from);
	}
}
