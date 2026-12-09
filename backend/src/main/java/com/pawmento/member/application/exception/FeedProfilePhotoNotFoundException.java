package com.pawmento.member.application.exception;

import com.pawmento.global.exception.ResourceNotFoundException;

// 그 자리에 사진이 없거나 media가 내줄 수 없는 상태다 (#1096)
public class FeedProfilePhotoNotFoundException extends ResourceNotFoundException {

	public FeedProfilePhotoNotFoundException() {
		super("프로필 사진을 찾을 수 없습니다.");
	}
}
