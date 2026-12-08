package com.pawmento.inquiry.application.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.inquiry.application.exception.InquiryAnswerConflictException;
import com.pawmento.inquiry.application.exception.InquiryClosedException;
import com.pawmento.inquiry.application.exception.InquiryNotFoundException;
import com.pawmento.inquiry.application.exception.InquiryRevocationRequiredException;
import com.pawmento.inquiry.application.port.in.AdminInquiryResult;
import com.pawmento.inquiry.application.port.in.AnswerInquiryCommand;
import com.pawmento.inquiry.application.port.in.AnswerInquiryUseCase;
import com.pawmento.inquiry.application.port.out.AnswerInquiryPort;
import com.pawmento.inquiry.application.port.out.CheckInquiryAdminAccessPort;
import com.pawmento.inquiry.application.port.out.LoadInquiryPort;
import com.pawmento.inquiry.domain.InquiryStatus;
import com.pawmento.inquiry.domain.InquiryText;

import lombok.RequiredArgsConstructor;

// 답변 저장과 수정 (#956-R4). 첫 저장에서 ANSWERED가 되고, 고치면 답변 시각과 답변한 관리자를 새로 쓴다
@Service
@RequiredArgsConstructor
class AnswerInquiryService implements AnswerInquiryUseCase {
	private final CheckInquiryAdminAccessPort access;
	private final LoadInquiryPort inquiries;
	private final AnswerInquiryPort answers;
	private final AdminInquiryResults results;
	private final Clock clock;

	@Override
	@Transactional
	public AdminInquiryResult answer(AnswerInquiryCommand command) {
		access.requireAdmin(command.adminId());
		String answer = InquiryText.answer(command.answer());
		var current = inquiries.findById(command.inquiryId()).orElseThrow(InquiryNotFoundException::new);
		// 탈퇴로 종료된 문의와 철회 처리 전의 위치 철회 문의는 답하지 않는다. 화면에서 입력칸을 닫는 것과 별개로 막는다 (#956-R4·R6)
		if (current.status() == InquiryStatus.CLOSED) throw new InquiryClosedException();
		if (current.isLocationWithdrawal() && current.revocation() == null)
			throw new InquiryRevocationRequiredException();
		if (current.version() != command.version()) throw new InquiryAnswerConflictException();
		// 읽은 뒤 다른 관리자가 먼저 커밋했으면 조건부 갱신이 아무 행도 바꾸지 못한다.
		// 철회 결과 저장도 version을 올리므로, 읽은 뒤 결과가 저장되어 종료된 문의에는 쓰지 않는다
		if (!answers.answer(current.id(), command.version(), answer, command.adminId(),
				clock.instant().truncatedTo(ChronoUnit.MICROS))) {
			throw new InquiryAnswerConflictException();
		}
		return results.of(inquiries.findById(current.id()).orElseThrow(InquiryNotFoundException::new));
	}
}
