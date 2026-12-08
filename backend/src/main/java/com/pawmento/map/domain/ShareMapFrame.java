package com.pawmento.map.domain;

import java.util.List;

/**
 * 산책 공유 카드의 지도 칸에 경로가 들어가도록 지도 중심과 확대 단계를 정한다 (#979-S11, S12).
 * 네이버 정적 지도와 화면이 같은 웹 메르카토르(256px 타일) 기준으로 계산해, 화면은 이 값으로 경로를 지도 위 같은 자리에 그린다.
 *
 * @param latitude 지도 중심 위도
 * @param longitude 지도 중심 경도
 * @param level 확대 단계
 * @param height 지도 논리 높이(px). 너비는 {@link #WIDTH}로 같다
 */
public record ShareMapFrame(double latitude, double longitude, int level, int height) {

	// 카드 지도 칸을 정적 지도 2배 해상도로 받는다. 논리 크기는 그 절반이다
	public static final int WIDTH = 424;
	// 이전 카드의 칸(848×334). 배포 전에 열어 둔 화면은 크기를 묻지 않고 이 크기로 경로를 겹치므로 기본값으로 둔다 (#1007-S21)
	public static final int HEIGHT = 167;
	// 지도를 키운 카드의 칸(848×560). 새 화면이 큰 지도를 요청할 때만 쓴다 (#1007-S20, S21)
	public static final int LARGE_HEIGHT = 280;
	public static final int SCALE = 2;

	// 경로가 칸 가장자리에 붙지 않게 남기는 여백(논리 px)
	static final int PADDING = 18;

	// 짧은 산책은 이 단계까지 당긴다. 더 당기면 건물 이름이 사라지고 길만 남는다
	static final int MAX_LEVEL = 18;
	static final int MIN_LEVEL = 6;

	public record Coordinate(double latitude, double longitude) {}

	public static ShareMapFrame fit(List<Coordinate> coordinates) {
		return fit(coordinates, HEIGHT);
	}

	public static ShareMapFrame fit(List<Coordinate> coordinates, int height) {
		if (coordinates.isEmpty()) throw new IllegalArgumentException("좌표가 없습니다.");
		double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
		for (Coordinate c : coordinates) {
			double x = mercatorX(c.longitude());
			double y = mercatorY(c.latitude());
			minX = Math.min(minX, x);
			maxX = Math.max(maxX, x);
			minY = Math.min(minY, y);
			maxY = Math.max(maxY, y);
		}
		int level = MAX_LEVEL;
		while (level > MIN_LEVEL && !fits(maxX - minX, maxY - minY, level, height)) level--;
		double centerX = (minX + maxX) / 2;
		double centerY = (minY + maxY) / 2;
		return new ShareMapFrame(latitudeOf(centerY), centerX * 360 - 180, level, height);
	}

	private static boolean fits(double width, double height, int level, int frameHeight) {
		double world = 256 * Math.pow(2, level);
		return width * world <= WIDTH - 2 * PADDING && height * world <= frameHeight - 2 * PADDING;
	}

	// 0~1 범위의 메르카토르 좌표. 화면(walkShareMap.ts)과 같은 식이다
	static double mercatorX(double longitude) {
		return (longitude + 180) / 360;
	}

	static double mercatorY(double latitude) {
		double sin = Math.sin(Math.toRadians(latitude));
		return 0.5 - Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI);
	}

	static double latitudeOf(double mercatorY) {
		return Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * mercatorY))));
	}

}
