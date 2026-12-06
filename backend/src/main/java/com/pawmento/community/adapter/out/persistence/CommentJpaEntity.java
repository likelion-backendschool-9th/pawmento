package com.pawmento.community.adapter.out.persistence;

import java.time.Instant;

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

	Comment toDomain() {
		return Comment.restore(id, postId, authorId, body, createdAt, editedAt, deletedAt, version);
	}

}
