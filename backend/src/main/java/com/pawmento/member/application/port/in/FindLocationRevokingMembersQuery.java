package com.pawmento.member.application.port.in;

import java.util.List;

// 위치를 보여 줄 기록의 작성자 id 목록. 화면 한 페이지에 나오는 작성자를 한 번에 묻는다 (#776)
public record FindLocationRevokingMembersQuery(List<Long> memberIds) {
}
