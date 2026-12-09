package com.pawmento.member.application.port.in;

// media가 회원 프로필 사진의 참조를 확인할 때 부른다 (#1096). 커뮤니티의 HasPostAttachmentUseCase와 같은 역할이다
public interface HasFeedProfilePhotoUseCase {

	boolean exists(Long assetId);

	long countByAssetId(Long assetId);
}
