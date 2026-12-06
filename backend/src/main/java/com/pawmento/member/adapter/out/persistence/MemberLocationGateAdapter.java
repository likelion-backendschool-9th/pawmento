package com.pawmento.member.adapter.out.persistence;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.exception.MemberLocationGateUnavailableException;
import com.pawmento.member.application.port.out.MemberLocationLockPort;

import lombok.RequiredArgsConstructor;

// 회원 단위 PostgreSQL 세션 advisory lock (#597 경합 8, #774).
// 트랜잭션이 아니라 게이트 전용 연결이 잠금을 쥐어, 외부 요청 동안에도 잠금이 유지된다.
// 5초 안에 못 잡으면 503이다. 잠금을 확실히 풀지 못하면 물리 연결을 버려 세션 종료로 풀리게 한다
@Component
@RequiredArgsConstructor
class MemberLocationGateAdapter implements MemberLocationLockPort {

	private static final Duration TIMEOUT = Duration.ofSeconds(5);

	private static final String KEY = "hashtextextended('member-location:' || cast(? as text), 0)";

	private final MemberLocationGatePool pool;

	// 같은 스레드에서 게이트를 겹쳐 잡지 않는다. 한 연결이 잠금 두 개를 쥐면 놓는 순서가 꼬인다
	private final ThreadLocal<Long> held = new ThreadLocal<>();

	@Override
	public <T> T withLock(Long memberId, Supplier<T> action) {
		if (held.get() != null) {
			throw new IllegalStateException("회원 위치 게이트 안에서 다시 게이트를 잡을 수 없습니다.");
		}
		Connection connection = open();
		boolean unlocked = false;
		try {
			acquire(connection, memberId);
			held.set(memberId);
			try {
				T result = action.get();
				requireAlive(connection);
				return result;
			}
			finally {
				held.remove();
				unlocked = unlock(connection, memberId);
			}
		}
		finally {
			// 획득에 실패했거나 해제 결과가 불명확하면 연결을 버린다. 세션이 끝나면 잠금도 풀린다
			if (!unlocked) {
				pool.dataSource().evictConnection(connection);
			}
			closeQuietly(connection);
		}
	}

	private Connection open() {
		try {
			return pool.dataSource().getConnection();
		}
		catch (SQLException e) {
			throw new MemberLocationGateUnavailableException(e);
		}
	}

	private void acquire(Connection connection, Long memberId) {
		long deadline = System.nanoTime() + TIMEOUT.toNanos();
		while (!query(connection, "select pg_try_advisory_lock(" + KEY + ")", memberId)) {
			if (System.nanoTime() >= deadline) {
				throw new MemberLocationGateUnavailableException(null);
			}
			try {
				Thread.sleep(25);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new MemberLocationGateUnavailableException(e);
			}
		}
	}

	private boolean unlock(Connection connection, Long memberId) {
		try {
			return query(connection, "select pg_advisory_unlock(" + KEY + ")", memberId);
		}
		catch (MemberLocationGateUnavailableException e) {
			return false;
		}
	}

	// 일을 마친 뒤 게이트 연결이 살아 있어야 그동안 잠금이 유지됐다고 볼 수 있다
	private void requireAlive(Connection connection) {
		try {
			if (!connection.isValid(1)) {
				throw new MemberLocationGateUnavailableException(null);
			}
		}
		catch (SQLException e) {
			throw new MemberLocationGateUnavailableException(e);
		}
	}

	private boolean query(Connection connection, String sql, Long memberId) {
		try (PreparedStatement statement = connection.prepareStatement(sql)) {
			statement.setQueryTimeout(1);
			statement.setLong(1, memberId);
			try (ResultSet result = statement.executeQuery()) {
				result.next();
				return result.getBoolean(1);
			}
		}
		catch (SQLException e) {
			throw new MemberLocationGateUnavailableException(e);
		}
	}

	private static void closeQuietly(Connection connection) {
		try {
			connection.close();
		}
		catch (SQLException ignored) {
			// 이미 버린 연결은 닫을 때 실패할 수 있다
		}
	}
}
