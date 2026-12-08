package com.pawmento.inquiry.adapter.out.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import com.pawmento.inquiry.application.port.out.AnswerInquiryPort;
import com.pawmento.inquiry.application.port.out.DeleteInquiriesPort;
import com.pawmento.inquiry.application.port.out.InquiryRevocationPort;
import com.pawmento.inquiry.application.port.out.LoadInquiryPagePort;
import com.pawmento.inquiry.application.port.out.LoadInquiryPort;
import com.pawmento.inquiry.application.port.out.SaveInquiryPort;
import com.pawmento.inquiry.domain.Inquiry;
import com.pawmento.inquiry.domain.InquiryRevocation;
import com.pawmento.inquiry.domain.InquiryStatus;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class InquiryPersistenceAdapter
		implements SaveInquiryPort, LoadInquiryPort, LoadInquiryPagePort, AnswerInquiryPort, DeleteInquiriesPort,
		InquiryRevocationPort {

	private static final Sort NEWEST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
	// 답변 대기는 먼저 온 문의부터 답하도록 오래된 순이다 (#956-R3)
	private static final Sort OLDEST = Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("id"));

	private final InquiryJpaRepository repository;

	@Override
	public Inquiry save(Inquiry inquiry) {
		return repository.saveAndFlush(InquiryJpaEntity.from(inquiry)).toDomain();
	}

	@Override
	public Optional<Inquiry> findById(Long inquiryId) {
		return repository.findById(inquiryId).map(InquiryJpaEntity::toDomain);
	}

	@Override
	public Slice ofMember(Long memberId, int page, int size) {
		return slice(repository.findByMemberId(memberId, PageRequest.of(page, size, NEWEST)));
	}

	@Override
	public Slice forAdmin(InquiryStatus status, int page, int size) {
		if (status == null) return slice(repository.findAll(PageRequest.of(page, size, NEWEST)));
		Sort sort = status == InquiryStatus.WAITING ? OLDEST : NEWEST;
		return slice(repository.findByStatus(status, PageRequest.of(page, size, sort)));
	}

	@Override
	public boolean answer(Long inquiryId, long expectedVersion, String answer, Long answeredBy, Instant answeredAt) {
		return repository.answer(inquiryId, expectedVersion, answer, answeredBy, answeredAt) == 1;
	}

	@Override
	public Optional<Inquiry> lock(Long inquiryId) {
		return repository.findForUpdate(inquiryId).map(InquiryJpaEntity::toDomain);
	}

	@Override
	public void assignRequestId(Long inquiryId, UUID requestId) {
		repository.assignRequestId(inquiryId, requestId);
	}

	@Override
	public void record(Long inquiryId, InquiryRevocation revocation, InquiryStatus status) {
		repository.recordRevocation(inquiryId, revocation.outcome(), revocation.processedAt(),
				revocation.processedBy(), revocation.revocationId(), revocation.revocationStatus(), status);
	}

	@Override
	public void deleteByMemberId(Long memberId) {
		repository.deleteByMemberIdInBulk(memberId);
	}

	private static Slice slice(Page<InquiryJpaEntity> page) {
		return new Slice(page.getContent().stream().map(InquiryJpaEntity::toDomain).toList(), page.getTotalElements());
	}
}
