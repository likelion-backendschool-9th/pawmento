package com.pawmento.community.adapter.out.persistence;

import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "post_attachment",
		indexes = @Index(name = "idx_post_attachment_asset", columnList = "asset_id"),
		uniqueConstraints = {
				@UniqueConstraint(name = "uk_post_attachment_asset", columnNames = {"post_id", "asset_id"}),
				@UniqueConstraint(name = "uk_post_attachment_order", columnNames = {"post_id", "sort_order"})
		})
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class PostAttachmentJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "post_id", nullable = false)
	@OnDelete(action = OnDeleteAction.CASCADE)
	private PostJpaEntity post;

	@Column(nullable = false)
	private Long assetId;

	@Column(nullable = false)
	private int sortOrder;

	PostAttachmentJpaEntity(PostJpaEntity post, Long assetId, int sortOrder) {
		this.post = post;
		this.assetId = assetId;
		this.sortOrder = sortOrder;
	}
}
