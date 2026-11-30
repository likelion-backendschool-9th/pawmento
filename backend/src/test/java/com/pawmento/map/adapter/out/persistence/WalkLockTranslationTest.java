package com.pawmento.map.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.stream.Stream;

import org.hibernate.exception.JDBCConnectionException;
import org.hibernate.exception.LockTimeoutException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import com.pawmento.global.exception.StorageUnavailableException;
import com.pawmento.map.application.exception.WalkPersistenceUnavailableException;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.PessimisticLockException;
import jakarta.persistence.Query;

// 잠금 호출이 실패할 때 기술 예외가 서비스까지 올라가지 않고 응용 예외로 바뀌는지만 본다. 진짜 DB는 쓰지 않는다
class WalkLockTranslationTest {

	private final EntityManager entityManager = mock(EntityManager.class);

	private final WalkPersistenceAdapter adapter = new WalkPersistenceAdapter(mock(WalkJpaRepository.class),
			mock(WalkPointJpaRepository.class), entityManager);

	static Stream<RuntimeException> connectionFailures() {
		return Stream.of(new JDBCConnectionException("db down", new SQLException("connection lost")),
				new DataAccessResourceFailureException("connection lost"));
	}

	@Test
	@DisplayName("#72-S10 잠금 호출에서 DB 연결 장애(JPA 예외나 스프링 데이터 접근 예외)와 잠금 대기 시간 초과(SQLSTATE 55P03, Hibernate LockTimeoutException을 PessimisticLockException이 감싼 모양 포함)는 저장소 일시 장애 예외로 바꾸고 원인을 보존하며, 분류되지 않은 JPA 예외는 그대로 올린다")
	void translatesLockFailures() {
		// 잠금 호출에서 DB 연결 장애(JPA 예외나 스프링 데이터 접근 예외)가 나면 저장소 일시 장애 예외로 바꾸고 원인을 보존한다
		for (RuntimeException cause : connectionFailures().toList()) {
			// 같은 mock을 다시 설정하므로 when() 대신 doThrow()를 쓴다(when()은 이미 던지게 설정한 호출을 실행한다)
			doThrow(cause).when(entityManager).createNativeQuery(anyString(), any(Class.class));

			assertThatThrownBy(() -> adapter.lock(10L)).as("%s", cause)
				.isInstanceOf(WalkPersistenceUnavailableException.class)
				.isInstanceOf(StorageUnavailableException.class)
				.hasCause(cause);
		}
		// 잠금 대기 시간 초과(SQLSTATE 55P03)는 Hibernate LockTimeoutException을 PessimisticLockException이 감싼 모양이어도 일시 장애로 바꾸고 원인을 보존하며, 분류되지 않은 JPA 예외는 그대로 올린다
		{
			// 실제 경로처럼 쿼리를 만들 때가 아니라 실행(getSingleResult)할 때, SQLSTATE 55P03을 단 예외가 난다
			LockTimeoutException hibernateFailure = new LockTimeoutException("lock timeout",
					new SQLException("lock timeout", "55P03"));
			PessimisticLockException cause = new PessimisticLockException("could not obtain lock", hibernateFailure);
			Query query = mock(Query.class);
			doReturn(query).when(entityManager).createNativeQuery(anyString(), any(Class.class));
			when(query.setParameter(anyString(), any())).thenReturn(query);
			when(query.getSingleResult()).thenThrow(cause);

			assertThatThrownBy(() -> adapter.lock(10L)).isInstanceOf(WalkPersistenceUnavailableException.class)
				.hasCause(cause);

			// 분류되지 않은 JPA 예외는 일시 장애로 바꾸지 않고 그대로 올린다
			PersistenceException unclassified = new PersistenceException("unclassified");
			doThrow(unclassified).when(query).getSingleResult();
			assertThatThrownBy(() -> adapter.lock(10L)).isSameAs(unclassified);
		}
	}

}
