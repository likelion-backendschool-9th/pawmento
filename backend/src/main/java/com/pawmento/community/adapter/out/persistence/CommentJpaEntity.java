package com.pawmento.community.adapter.out.persistence;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.pawmento.community.domain.Comment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "comments", indexes = @Index(name = "idx_comments_post_id", columnList = "post_id, id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class CommentJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long postId;

	@Column(nullable = false, updatable = false)
	private Long authorId;

	@Column(nullable = false, length = Comment.BODY_MAX_LENGTH)
	private String body;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	private Instant editedAt;

	// 지우지 않은 댓글은 null이다
	private Instant deletedAt;

	@Version
	private Long version;

	static CommentJpaEntity create(Comment comment, Instant now) {
		CommentJpaEntity entity = new CommentJpaEntity();
		entity.postId = comment.getPostId();
		entity.authorId = comment.getAuthorId();
		entity.body = comment.getBody();
		entity.createdAt = now;
		return entity;
	}

	static CommentJpaEntity changed(Comment comment, Instant now) {
		CommentJpaEntity entity = new CommentJpaEntity();
		entity.id = comment.getId();
		entity.postId = comment.getPostId();
		entity.authorId = comment.getAuthorId();
		entity.body = comment.getBody();
		entity.createdAt = comment.getCreatedAt();
		entity.version = comment.getVersion();
		if (comment.isDeleted()) {
			// 지울 때는 고친 시각을 바꾸지 않는다
			entity.editedAt = comment.getEditedAt();
			entity.deletedAt = now;
		}
		else {
			// 내용이 그대로인 수정도 같은 마이크로초 안에서 버전을 올린다.
			Instant editedAt = comment.getEditedAt();
			entity.editedAt = editedAt == null || now.isAfter(editedAt) ? now : editedAt.plus(1, ChronoUnit.MICROS);
		}
		return entity;
	}

	Comment toDomain() {
		return Comment.restore(id, postId, authorId, body, createdAt, editedAt, deletedAt, version);
	}

}
