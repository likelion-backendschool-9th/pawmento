package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.ListMemberSuspensionsUseCase;
import com.pawmento.member.application.port.in.MemberSuspensionHistory;
import com.pawmento.member.application.port.in.MemberSuspensionResult;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.MemberSuspensionPort;
import com.pawmento.member.domain.MemberSuspension;

import lombok.RequiredArgsConstructor;

// 지금 정지와 최근 50건 (#1017-R4). 지금 정지가 있는 동안 새 정지를 만들 수 없으므로 지금 정지는 늘 가장 최근 정지다
@Service
@RequiredArgsConstructor
public class ListMemberSuspensionsService implements ListMemberSuspensionsUseCase {

	private final LoadMemberPort loadMemberPort;

	private final MemberSuspensionPort suspensions;

	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public MemberSuspensionHistory list(Long memberId) {
		Instant now = Instant.now(clock);
		MemberSuspensionTargets.visible(loadMemberPort.loadById(memberId), now).orElseThrow(MemberNotFoundException::new);
		List<MemberSuspension> recent = suspensions.findRecent(memberId, LIMIT);
		MemberSuspensionResult active = recent.stream().filter(suspension -> suspension.isActiveAt(now)).findFirst()
			.map(MemberSuspensionResult::from).orElse(null);
		return new MemberSuspensionHistory(active, recent.stream().map(MemberSuspensionResult::from).toList());
	}
}
