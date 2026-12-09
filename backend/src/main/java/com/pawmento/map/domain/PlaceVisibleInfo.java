package com.pawmento.map.domain;

/**
 * 지도와 장소 카드에 보이는 정보. 원본 관리번호만 다르고 이 값이 모두 같은 장소는 같은 장소로 보고 하나만 저장한다(#1069).
 * 가져온 행과 저장된 장소를 같은 기준으로 세는 데도 쓴다.
 */
public record PlaceVisibleInfo(String name, String address, String phone, double latitude, double longitude,
		boolean open24h, Open24hBasis open24hBasis, String openingHours, String closedDays) {
}
