package com.pawmento.member.application.port.in;

// 다른 도메인이 확인자료를 남길 때 보내는 값. 도메인을 노출하지 않으려고 종류를 따로 둔다 (#510-R3)
public record RecordLocationUsageCommand(Long memberId, Purpose purpose, Source source, Recipient recipient,
		Long recipientMemberId) {

	public enum Purpose {
		WALK_RECORD, DIARY_LOCATION, ADDRESS_LOOKUP, FAMILY_VIEW, NEAR_ME
	}

	public enum Source {
		DEVICE, PHOTO, MANUAL
	}

	public enum Recipient {
		OPERATOR, NAVER, FAMILY
	}
}
