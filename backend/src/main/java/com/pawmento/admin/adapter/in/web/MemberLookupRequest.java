package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.adapter.in.web.exception.InvalidMemberLookupRequestException;
import com.pawmento.admin.application.port.in.LookupMemberQuery;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

// 본문을 JsonNode로 받아 직접 확인한다. 레코드로 받으면 Jackson이 숫자 memberId를 문자열로 바꿔 받아 버린다 (#665-R1)
final class MemberLookupRequest {
  // 앞자리 0 없는 1 이상의 십진수. 19자리는 Long 범위를 넘을 수 있어 변환할 때 한 번 더 확인한다
  private static final Pattern MEMBER_ID = Pattern.compile("[1-9][0-9]{0,18}");
  private static final Pattern TAG = Pattern.compile("[0-9]{4}");

  private MemberLookupRequest() {}

  static LookupMemberQuery parse(Long adminId, JsonNode body) {
    if (body == null || !body.isObject()) throw new InvalidMemberLookupRequestException();
    JsonNode memberId = value(body, "memberId"), nickname = value(body, "nickname"), tag = value(body, "tag");
    boolean byNickname = nickname != null || tag != null;
    if ((memberId != null) == byNickname) throw new InvalidMemberLookupRequestException();
    if (memberId != null) return new LookupMemberQuery(adminId, memberId(memberId), null, null);
    if (nickname == null || tag == null || !nickname.isString() || !tag.isString())
      throw new InvalidMemberLookupRequestException();
    String name = nickname.stringValue().strip();
    if (name.isEmpty() || !TAG.matcher(tag.stringValue()).matches()) throw new InvalidMemberLookupRequestException();
    return new LookupMemberQuery(adminId, null, name, tag.stringValue());
  }

  private static Long memberId(JsonNode value) {
    if (!value.isString() || !MEMBER_ID.matcher(value.stringValue()).matches())
      throw new InvalidMemberLookupRequestException();
    try {
      return Long.parseLong(value.stringValue());
    } catch (NumberFormatException overflow) {
      throw new InvalidMemberLookupRequestException();
    }
  }

  // 없거나 null이면 보내지 않은 것으로 본다
  private static JsonNode value(JsonNode body, String name) {
    JsonNode value = body.get(name);
    return value == null || value.isNull() ? null : value;
  }
}
