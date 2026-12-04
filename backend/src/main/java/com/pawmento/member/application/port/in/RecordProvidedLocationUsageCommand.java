package com.pawmento.member.application.port.in;

import java.util.List;

// 한 응답에서 보여 주거나 밖으로 보낸 위치의 확인자료 목록. 입력은 Command 하나로 감싼다 (#677 리뷰)
public record RecordProvidedLocationUsageCommand(List<RecordLocationUsageCommand> usages) {

	public RecordProvidedLocationUsageCommand {
		usages = List.copyOf(usages);
	}
}
