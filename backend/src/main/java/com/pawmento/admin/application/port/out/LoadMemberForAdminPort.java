package com.pawmento.admin.application.port.out;

import com.pawmento.admin.application.port.in.MemberLookupResult;
import java.util.Optional;

// 관리자 회원 기본 조회에 쓰는 member 조회다 (#665, #883)
public interface LoadMemberForAdminPort {
  /** 탈퇴하지 않았거나 보관 기한 안의 탈퇴 회원만 돌려준다. 보관 기한과 상태 판정은 member가 한다 */
  Optional<MemberLookupResult> byId(Long memberId);

  Optional<MemberLookupResult> byNicknameAndTag(String nickname, String tag);
}
