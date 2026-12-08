package com.pawmento.inquiry.application.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.inquiry.application.exception.InquiryAnswerConflictException;
import com.pawmento.inquiry.application.exception.InquiryNotFoundException;
import com.pawmento.inquiry.application.port.in.AdminInquiryResult;
import com.pawmento.inquiry.application.port.in.AnswerInquiryCommand;
import com.pawmento.inquiry.application.port.in.AnswerInquiryUseCase;
import com.pawmento.inquiry.application.port.out.AnswerInquiryPort;
import com.pawmento.inquiry.application.port.out.CheckInquiryAdminAccessPort;
import com.pawmento.inquiry.application.port.out.LoadInquiryPort;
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
		if (current.version() != command.version()) throw new InquiryAnswerConflictException();
		// 읽은 뒤 다른 관리자가 먼저 커밋했으면 조건부 갱신이 아무 행도 바꾸지 못한다
		if (!answers.answer(current.id(), command.version(), answer, command.adminId(),
				clock.instant().truncatedTo(ChronoUnit.MICROS))) {
			throw new InquiryAnswerConflictException();
		}
		return results.of(inquiries.findById(current.id()).orElseThrow(InquiryNotFoundException::new));
	}
}
