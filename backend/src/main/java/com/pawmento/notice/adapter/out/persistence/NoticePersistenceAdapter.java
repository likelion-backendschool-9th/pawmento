package com.pawmento.notice.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import com.pawmento.notice.application.port.out.NoticePort;
import com.pawmento.notice.domain.Notice;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class NoticePersistenceAdapter implements NoticePort {
	private static final Sort NEWEST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

	private final NoticeJpaRepository repository;

	@Override
	public Notice save(Notice notice) {
		return repository.saveAndFlush(NoticeJpaEntity.from(notice)).toDomain();
	}

	@Override
	public Optional<Notice> findById(Long noticeId) {
		return repository.findById(noticeId).map(NoticeJpaEntity::toDomain);
	}

	@Override
	public Page page(int page, int size) {
		var result = repository.findAll(PageRequest.of(page, size, NEWEST));
		return new Page(result.getContent().stream().map(NoticeJpaEntity::toDomain).toList(),
				result.getTotalElements());
	}

	@Override
	public List<Notice> olderThan(Instant createdAt, Long noticeId, int limit) {
		var rows = createdAt == null ? repository.newest(Limit.of(limit))
				: repository.olderThan(createdAt, noticeId, Limit.of(limit));
		return rows.stream().map(NoticeJpaEntity::toDomain).toList();
	}

	@Override
	public boolean edit(Long noticeId, long expectedVersion, String title, String body, Long updatedBy,
			Instant updatedAt) {
		return repository.edit(noticeId, expectedVersion, title, body, updatedBy, updatedAt) == 1;
	}

	@Override
	public boolean delete(Long noticeId, long expectedVersion) {
		return repository.deleteIfVersion(noticeId, expectedVersion) == 1;
	}

	@Override
	public boolean exists(Long noticeId) {
		return repository.existsById(noticeId);
	}
}
