package com.pawmento.member.domain;

// 위치정보 이용·제공사실 확인자료 한 줄. 위치정보(좌표·장소 이름)와 위치를 가리키는 ID는 담지 않는다
// (#510-R1, 위치정보법 제2조 제5호)
public record LocationUsage(Long memberId, Purpose purpose, Source source, Recipient recipient,
		Long recipientMemberId) {

	// 기록한 날부터 6개월 보관한다 (#510-R4, 위치정보 이용약관 제6조 ②)
	public static final int RETENTION_MONTHS = 6;

	// 무엇에 썼나(이용·제공 방법)
	public enum Purpose {
		WALK_RECORD, DIARY_LOCATION, ADDRESS_LOOKUP, FAMILY_VIEW, NEAR_ME
	}

	// 어디서 얻었나(취득경로)
	public enum Source {
		DEVICE, PHOTO, MANUAL
	}

	// 누구에게 갔나(제공받는 자)
	public enum Recipient {
		OPERATOR, NAVER, FAMILY
	}

	// 아래 검사는 회원이 보낸 값이 아니라 부르는 코드의 실수를 막는 것이라, 도메인 예외(4xx)가 아니라
	// IllegalArgumentException(500)으로 둔다. 잘못 부르면 응답이 아니라 로그로 드러나야 한다 (#667 리뷰)
	public LocationUsage {
		if (memberId == null || purpose == null || source == null || recipient == null) {
			throw new IllegalArgumentException("확인자료의 주인·용도·취득경로·제공받는 자는 비울 수 없습니다.");
		}
		// 가족에게 보여 준 기록에만 받은 회원이 있고, 그때는 반드시 있다
		if ((recipient == Recipient.FAMILY) != (recipientMemberId != null)) {
			throw new IllegalArgumentException("가족에게 보여 준 기록에만 받은 회원이 있어야 합니다.");
		}
		// 가족 표시는 가족에게만 가고, 가족에게 가는 것은 가족 표시뿐이다
		if ((purpose == Purpose.FAMILY_VIEW) != (recipient == Recipient.FAMILY)) {
			throw new IllegalArgumentException("가족 표시와 가족 제공은 함께 와야 합니다.");
		}
		// 본인이 자기 위치를 다시 보는 것은 기록하지 않는다. 부르는 쪽이 본인 핀을 거르지 못해도 여기서 막는다 (#510-R2, #667 리뷰)
		if (memberId.equals(recipientMemberId)) {
			throw new IllegalArgumentException("본인에게 보여 준 것은 확인자료로 남기지 않습니다.");
		}
	}
}
