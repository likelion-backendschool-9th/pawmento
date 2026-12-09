package com.pawmento.member.application.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.pawmento.member.application.exception.InvalidOperatorRevocationException;
import com.pawmento.member.application.exception.LocationConsentChangedException;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.exception.OperatorAccessDeniedException;
import com.pawmento.member.application.port.in.OperatorLocationRevocationResult;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentResult;
import com.pawmento.member.application.port.in.RevokeLocationConsentByOperatorCommand;
import com.pawmento.member.application.port.in.RevokeLocationConsentByOperatorUseCase;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.MemberRole;

import lombok.RequiredArgsConstructor;

// 메일로 받은 위치정보 동의 철회를 운영자가 처리한다 (#828-S6, 위치정보 이용약관 제8조 ①·④).
// 계정 위치정보 동의 모드에서는 본인과 동의 세대를 확인한 전체 철회를 처리한다 (#1049-R4).
// 전체 철회는 회원 위치 게이트를 잡으므로 트랜잭션 밖에서 부른다
@Service
@RequiredArgsConstructor
public class RevokeLocationConsentByOperatorService implements RevokeLocationConsentByOperatorUseCase {

	private static final Logger log = LoggerFactory.getLogger(RevokeLocationConsentByOperatorService.class);

	private final LoadMemberPort loadMemberPort;
	private final LocationConsentService revokeLocationConsent;

	@Override
	public Target findTarget(Long operatorId, String email) {
		requireAdmin(operatorId);
		Member member = findActiveMember(email);
		return new Target(member.getId(), member.getLocationConsentRevision());
	}

	@Override
	public OperatorLocationRevocationResult revoke(RevokeLocationConsentByOperatorCommand command) {
		requireAdmin(command.operatorId());
		Long memberId = findActiveMember(command.email()).getId();
		if (command.expectedMemberId() != null && !command.expectedMemberId().equals(memberId)) {
			throw new LocationConsentChangedException();
		}
		if (Boolean.FALSE.equals(command.eraseStoredLocations())) {
			revokeLocationConsent.revokeByOperator(command.operatorId(), memberId, command.requestId());
			log.info("운영자 {}가 회원 {}의 위치정보 동의 철회를 처리했습니다. 요청 {}", command.operatorId(), memberId,
					command.requestId());
			return OperatorLocationRevocationResult.consentOnly(memberId);
		}
		RevokeAllLocationConsentResult result = revokeLocationConsent.revokeAllByOperator(
				command.operatorId(), memberId, command.requestId(), command.expectedRevision());
		if (result.outcome() == RevokeAllLocationConsentResult.Outcome.STALE_CONSENT_REVISION) {
			throw new LocationConsentChangedException();
		}
		log.info("운영자 {}가 회원 {}의 위치정보 동의 철회와 저장 위치 삭제를 받았습니다. 요청 {}, 작업 {}", command.operatorId(),
				memberId, command.requestId(), result.revocationId());
		return new OperatorLocationRevocationResult(memberId, result.revocationId(), result.status());
	}

	private Member findActiveMember(String email) {
		if (email == null || email.isBlank()) {
			throw new InvalidOperatorRevocationException();
		}
		return loadMemberPort.loadByEmail(Member.normalizeEmail(email))
			.filter(found -> !found.isWithdrawn())
			.orElseThrow(MemberNotFoundException::new);
	}

	// 쿠키의 역할이 아니라 지금 역할로 확인한다. 권한을 회수한 뒤의 기존 세션도 거절한다 (#645-R5와 같은 방식)
	private void requireAdmin(Long operatorId) {
		boolean admin = operatorId != null && loadMemberPort.loadById(operatorId)
			.filter(operator -> !operator.isWithdrawn() && operator.getRole() == MemberRole.ADMIN)
			.isPresent();
		if (!admin) {
			throw new OperatorAccessDeniedException();
		}
	}
}
