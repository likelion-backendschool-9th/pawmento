package com.pawmento.admin.application.port.in;

import java.util.List;

public record MemberSuspensionHistoryResult(MemberSuspensionView active, List<MemberSuspensionView> items) {
}
