package com.pawmento.member.adapter.out.persistence;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.stereotype.Repository;

import com.pawmento.member.application.port.out.DeleteLocationUsagePort;
import com.pawmento.member.application.port.out.SaveLocationUsagePort;
import com.pawmento.member.domain.LocationUsage;

import lombok.RequiredArgsConstructor;

// 확인자료의 넣기와 지우기 (#510-R1·R4). 부르는 쪽의 트랜잭션에 함께 들어간다
@Repository
@RequiredArgsConstructor
class LocationUsagePersistenceAdapter implements SaveLocationUsagePort, DeleteLocationUsagePort {

	private final JdbcTemplate jdbc;

	// 같은 날 같은 내용의 한 줄은 고유 인덱스(ux_location_usage_daily)가 지킨다. 이미 있으면 넣지 않아 두 요청이 동시에 와도 한 줄이다 (#510-R1)
	@Override
	public void save(LocationUsage usage, Instant usedAt, LocalDate usedOn) {
		jdbc.update("""
				insert into location_usage_records
				  (member_id, purpose, source, recipient, recipient_member_id, used_at, used_on)
				values (?, ?, ?, ?, ?, ?, ?)
				on conflict do nothing
				""", usage.memberId(), usage.purpose().name(), usage.source().name(), usage.recipient().name(),
				new SqlParameterValue(Types.BIGINT, usage.recipientMemberId()), Timestamp.from(usedAt), usedOn);
	}

	@Override
	public int deleteUsedBefore(Instant cutoff) {
		return jdbc.update("delete from location_usage_records where used_at < ?", Timestamp.from(cutoff));
	}

	@Override
	public void deleteOf(Long memberId) {
		jdbc.update("delete from location_usage_records where member_id = ?", memberId);
	}

}
