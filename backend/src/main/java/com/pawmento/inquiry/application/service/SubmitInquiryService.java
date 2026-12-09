package com.pawmento.inquiry.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.inquiry.application.exception.InvalidLocationWithdrawalException;
import com.pawmento.inquiry.application.port.in.MyInquiryResult;
import com.pawmento.inquiry.application.port.in.SubmitInquiryCommand;
import com.pawmento.inquiry.application.port.in.SubmitInquiryUseCase;
import com.pawmento.inquiry.application.port.out.LoadLocationConsentRevisionPort;
import com.pawmento.inquiry.application.port.out.SaveInquiryPort;
import com.pawmento.inquiry.domain.Inquiry;
import com.pawmento.inquiry.domain.InquiryCategory;

// 문의 등록 (#956-R1·R6). 위치 철회는 설정 스위치가 켜졌을 때만 받는다. 회원이 철회를 보낼 수 있는데
// 관리자가 처리할 화면이 없는 배포를 만들지 않도록, 5단계 화면을 배포할 때 켠다 (#956 작업 순서)
@Service
class SubmitInquiryService implements SubmitInquiryUseCase {
	private final SaveInquiryPort inquiries;
	private final LoadLocationConsentRevisionPort consentRevisions;
	private final Clock clock;
	private final boolean locationWithdrawalEnabled;

	SubmitInquiryService(SaveInquiryPort inquiries, LoadLocationConsentRevisionPort consentRevisions, Clock clock,
			@Value("${pawmento.inquiry.location-withdrawal.enabled:false}") boolean locationWithdrawalEnabled) {
		this.inquiries = inquiries;
		this.consentRevisions = consentRevisions;
		this.clock = clock;
		this.locationWithdrawalEnabled = locationWithdrawalEnabled;
	}

	@Override
	@Transactional
	public MyInquiryResult submit(SubmitInquiryCommand command) {
		InquiryCategory category = InquiryCategory.acceptForSubmit(command.category(), locationWithdrawalEnabled);
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		if (category != InquiryCategory.LOCATION_WITHDRAWAL) {
			if (command.eraseStoredLocations() != null)
				throw new InvalidLocationWithdrawalException(InvalidLocationWithdrawalException.NOT_ALLOWED);
			return MyInquiryResult.from(inquiries.save(
					Inquiry.submit(command.memberId(), category, command.title(), command.content(), now)));
		}
		boolean accountWithdrawal = consentRevisions.accountWithdrawalEnabled();
		Boolean eraseStoredLocations = command.eraseStoredLocations();
		if (accountWithdrawal && Boolean.FALSE.equals(eraseStoredLocations)) {
			throw new InvalidLocationWithdrawalException(
					"최신 문의 화면에서 위치정보 동의 철회를 다시 요청해 주세요.");
		}
		if (!accountWithdrawal && eraseStoredLocations == null) {
			throw new InvalidLocationWithdrawalException(InvalidLocationWithdrawalException.MISSING);
		}
		// 세대를 읽은 뒤 저장 전에 동의가 끼면 저장한 세대가 더 작아 처리 때 보류로 간다. 새 동의를 지우는 쪽으로 틀리지 않는다
		long revision = consentRevisions.currentRevision(command.memberId());
		return MyInquiryResult.from(inquiries.save(Inquiry.submitLocationWithdrawal(command.memberId(),
				command.title(), command.content(), accountWithdrawal || Boolean.TRUE.equals(eraseStoredLocations), revision, now)));
	}
}
