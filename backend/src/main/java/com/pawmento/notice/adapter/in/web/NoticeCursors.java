package com.pawmento.notice.adapter.in.web;

import static com.pawmento.notice.adapter.in.web.exception.InvalidNoticeRequestException.CURSOR;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import com.pawmento.notice.adapter.in.web.exception.InvalidNoticeRequestException;
import com.pawmento.notice.application.port.in.NoticeCursor;

// 커서 문자열: "작성 시각(에포크 마이크로초):공지 ID"를 URL-safe Base64(패딩 없음)로 감싼다 (#1065-R4).
// 화면은 해석하지 않고 그대로 돌려보낸다. 작성 시각은 저장할 때 마이크로초로 자른다
final class NoticeCursors {
	private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
	private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
	// 공지 작성 시각으로 받는 범위. PostgreSQL timestamp가 담지 못하는 시각이 조회까지 가서 500이 되지 않게 먼저 막는다 (PR #1082 리뷰)
	private static final long MIN_MICROS = 0L;
	private static final long MAX_MICROS = 253_402_300_799_999_999L; // 9999-12-31T23:59:59.999999Z

	private NoticeCursors() {
	}

	static String encode(NoticeCursor cursor) {
		Instant at = cursor.createdAt();
		long micros = Math.addExact(Math.multiplyExact(at.getEpochSecond(), 1_000_000L), at.getNano() / 1_000);
		return ENCODER.encodeToString((micros + ":" + cursor.noticeId()).getBytes(StandardCharsets.US_ASCII));
	}

	static NoticeCursor decode(String raw) {
		if (raw == null || !raw.matches("[A-Za-z0-9_-]{1,64}")) throw new InvalidNoticeRequestException(CURSOR);
		try {
			String text = new String(DECODER.decode(raw), StandardCharsets.US_ASCII);
			if (!text.matches("-?[0-9]{1,19}:[1-9][0-9]{0,18}")) throw new InvalidNoticeRequestException(CURSOR);
			String[] parts = text.split(":");
			long micros = Long.parseLong(parts[0]);
			long id = Long.parseLong(parts[1]);
			if (micros < MIN_MICROS || micros > MAX_MICROS) throw new InvalidNoticeRequestException(CURSOR);
			Instant at = Instant.ofEpochSecond(Math.floorDiv(micros, 1_000_000L),
					Math.floorMod(micros, 1_000_000L) * 1_000L);
			return new NoticeCursor(at, id);
		} catch (IllegalArgumentException | java.time.DateTimeException invalid) {
			// Base64가 아니거나 숫자가 long·Instant 범위를 넘는 경우
			throw new InvalidNoticeRequestException(CURSOR);
		}
	}
}
