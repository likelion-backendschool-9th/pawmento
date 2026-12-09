package com.pawmento.member.adapter.out.persistence;

import com.pawmento.member.domain.FeedProfile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 피드 프로필 (#1096). 회원마다 한 줄이고 회원 id가 키다.
// 사진 열은 media 자산 id만 담는다. 다른 도메인 테이블이라 외래 키는 걸지 않고 media의 참조 수로 지킨다
@Getter
@Entity
@Table(name = "member_feed_profile")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class FeedProfileJpaEntity {

	@Id
	@Column(name = "member_id")
	private Long memberId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "member_id", insertable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_member_feed_profile_member"))
	private MemberJpaEntity member;

	@Column(nullable = false, length = FeedProfile.BIO_MAX_LENGTH)
	private String bio;

	@Column
	private Long avatarAssetId;

	@Column
	private Long coverAssetId;

	static FeedProfileJpaEntity from(FeedProfile profile) {
		FeedProfileJpaEntity entity = new FeedProfileJpaEntity();
		entity.memberId = profile.memberId();
		entity.bio = profile.bio();
		entity.avatarAssetId = profile.avatarAssetId();
		entity.coverAssetId = profile.coverAssetId();
		return entity;
	}

	FeedProfile toDomain() {
		return new FeedProfile(memberId, bio, avatarAssetId, coverAssetId);
	}
}
