package com.pawmento.community.application.port.in;

// 작성자별 목록을 이미지 유무로 거른다. 보내지 않으면(null) 모두다 (#361-S15).
// 글에 첨부가 하나라도 있으면 이미지 글이다. 커뮤니티 첨부는 이미지만 받는다(#499)
public enum PostMediaFilter {

	IMAGE,

	TEXT

}
