package com.pawmento.member.application.port.in;

import java.util.List;

// active는 지금 정지(없으면 null), items는 최근 정지부터 50건이다. 지금 정지도 items에 들어 있다 (#1017-R4)
public record MemberSuspensionHistory(MemberSuspensionResult active, List<MemberSuspensionResult> items) {
}
