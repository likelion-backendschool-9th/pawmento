package com.pawmento.inquiry.application.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.inquiry.application.port.in.MyInquiryResult;
import com.pawmento.inquiry.application.port.in.SubmitInquiryCommand;
import com.pawmento.inquiry.application.port.in.SubmitInquiryUseCase;
import com.pawmento.inquiry.application.port.out.SaveInquiryPort;
import com.pawmento.inquiry.domain.Inquiry;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class SubmitInquiryService implements SubmitInquiryUseCase {
	private final SaveInquiryPort inquiries;
	private final Clock clock;

	@Override
	@Transactional
	public MyInquiryResult submit(SubmitInquiryCommand command) {
		Inquiry inquiry = Inquiry.submit(command.memberId(), command.category(), command.title(), command.content(),
				clock.instant().truncatedTo(ChronoUnit.MICROS));
		return MyInquiryResult.from(inquiries.save(inquiry));
	}
}
