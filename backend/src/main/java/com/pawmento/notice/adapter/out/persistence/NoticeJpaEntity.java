package com.pawmento.notice.adapter.out.persistence;

import java.time.Instant;

import com.pawmento.notice.domain.Notice;
import com.pawmento.notice.domain.NoticeText;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

// 다른 도메인 테이블에 외래 키를 걸지 않고 관리자 ID만 둔다. 관리자가 하드 삭제돼도 공지는 남는다 (#1065-R5).
// version은 @Version이 아니라 조건부 갱신(NoticeJpaRepository.edit)이 올린다
@Entity
@Table(name = "notice", indexes = @Index(name = "ix_notice_created", columnList = "created_at desc, id desc"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class NoticeJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = NoticeText.TITLE_MAX)
	private String title;

	@Column(nullable = false, length = NoticeText.BODY_MAX)
	private String body;

	@Column(nullable = false)
	private Instant createdAt;

	@Column(nullable = false)
	private Long createdBy;

	private Instant updatedAt;

	private Long updatedBy;

	@Column(nullable = false)
	private long version;

	static NoticeJpaEntity from(Notice notice) {
		NoticeJpaEntity entity = new NoticeJpaEntity();
		entity.id = notice.id();
		entity.title = notice.title();
		entity.body = notice.body();
		entity.createdAt = notice.createdAt();
		entity.createdBy = notice.createdBy();
		entity.updatedAt = notice.updatedAt();
		entity.updatedBy = notice.updatedBy();
		entity.version = notice.version();
		return entity;
	}

	Notice toDomain() {
		return new Notice(id, title, body, createdAt, createdBy, updatedAt, updatedBy, version);
	}
}
