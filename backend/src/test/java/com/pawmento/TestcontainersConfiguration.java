package com.pawmento;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.PropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * 테스트 JVM 하나에 Postgres 컨테이너를 하나만 띄우고, Spring 컨텍스트마다 새 데이터베이스를 만들어 준다.
 *
 * <p>컨테이너를 {@code @Bean}으로 두면 컨텍스트가 새로 뜰 때마다 컨테이너도 새로 떠서 기동 시간이
 * 테스트 클래스 수만큼 반복된다. 그렇다고 한 데이터베이스를 같이 쓰면 앱이 시작할 때 도는 스키마 스크립트와
 * 백필 검사가 다른 테스트가 남긴 데이터를 보게 된다. 그래서 컨테이너만 같이 쓰고, 컨텍스트는 예전처럼
 * 빈 데이터베이스에서 시작한다.
 *
 * <p>컨테이너는 Spring 빈이 아니라 static 필드다. 컨텍스트 캐시가 컨텍스트를 내보낼 때 컨테이너가 같이
 * 멈추지 않게 하기 위해서다. 종료는 Testcontainers(Ryuk)가 JVM이 끝날 때 한다.
 *
 * <p>캐시에 남은 컨텍스트들이 같은 서버에 연결하므로 유휴 연결을 줄이고(testcontainers.properties)
 * 연결 한도를 기본값 100보다 넉넉히 둔다.
 *
 * <p>DB와 달리 파일 경로(PAWMENTO_MEDIA_ROOT)는 같은 JVM의 컨텍스트끼리 같이 쓴다(build.gradle). 미디어·엽서 정리
 * worker는 {@code Clock - 24시간}보다 오래되고 자기 DB에 없는 파일을 지우고, 캐시에 남은 컨텍스트에서도 계속 돈다.
 * 그래서 {@code Clock}을 실제보다 앞선 시각으로 바꾸는 테스트는 {@code pawmento.media.worker.enabled=false}와
 * {@code pawmento.postcard.worker.enabled=false}를 켠다(예: NicknameScenarioTest). 켜 두면 다른 테스트가 올린 파일을
 * 고아로 보고 지울 수 있다.
 */
@TestConfiguration(proxyBeanMethods = false)
@PropertySource("classpath:testcontainers.properties")
public class TestcontainersConfiguration {

	private static final AtomicInteger DATABASES = new AtomicInteger();

	// 처음 쓸 때 띄운다. static 초기화에서 띄우면 실패했을 때 ExceptionInInitializerError, 이후에는
	// NoClassDefFoundError로만 보여 원인을 찾기 어렵다. 실패하면 다음 컨텍스트가 다시 시도하고 같은 원인을 보여 준다.
	private static PostgreSQLContainer postgres;

	@Bean
	JdbcConnectionDetails postgresConnectionDetails() {
		PostgreSQLContainer container = postgres();
		String url = createDatabase(container, "context_" + DATABASES.incrementAndGet());
		return new JdbcConnectionDetails() {
			@Override
			public String getJdbcUrl() {
				return url;
			}

			@Override
			public String getUsername() {
				return container.getUsername();
			}

			@Override
			public String getPassword() {
				return container.getPassword();
			}
		};
	}

	private static synchronized PostgreSQLContainer postgres() {
		if (postgres == null) {
			// compose.yaml과 같은 이미지를 쓴다
			PostgreSQLContainer container = new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
				.withCommand(postgresCommand());
			try {
				container.start();
			}
			catch (RuntimeException e) {
				throw new IllegalStateException(
						"테스트용 Postgres 컨테이너를 띄우지 못했습니다. Docker가 켜져 있는지, postgres:18-alpine 이미지를 받을 수 있는지 확인하세요.",
						e);
			}
			postgres = container;
		}
		return postgres;
	}

	// 실제 Compose의 DB 명령을 그대로 사용해 로그 보호 설정의 이탈을 검출한다.
	private static String[] postgresCommand() {
		Path root = Path.of("").toAbsolutePath();
		while (root != null && !(Files.exists(root.resolve("compose.yaml"))
				&& Files.exists(root.resolve("backend/compose.yaml")))) root = root.getParent();
		if (root == null) throw new IllegalStateException("저장소 Compose 파일을 찾지 못했습니다.");
		List<String> command = composeCommand(root.resolve("compose.yaml"), "db");
		if (!command.equals(composeCommand(root.resolve("backend/compose.yaml"), "postgres")))
			throw new IllegalStateException("로컬·배포 PostgreSQL 명령이 다릅니다.");
		var args = new ArrayList<>(command);
		args.addAll(List.of("-c", "max_connections=400"));
		return args.toArray(String[]::new);
	}

	private static List<String> composeCommand(Path path, String service) {
		try (var input = Files.newInputStream(path)) {
			Map<?, ?> document = new Yaml(new SafeConstructor(new LoaderOptions())).load(input);
			var services = (Map<?, ?>) document.get("services");
			var definition = (Map<?, ?>) services.get(service);
			var args = (List<?>) definition.get("command");
			if (args == null || args.isEmpty() || !"postgres".equals(args.getFirst()))
				throw new IllegalStateException("PostgreSQL Compose 명령이 없습니다.");
			return args.stream().map(String.class::cast).toList();
		} catch (IOException e) {
			throw new IllegalStateException("PostgreSQL Compose 명령을 읽지 못했습니다.", e);
		}
	}

	/** 테스트와 연결된 동일 DB 컨테이너의 서버 로그. 자격 증명/접속 URL은 반환하지 않는다. */
	public static String postgresLogs() {
		return postgres().getLogs();
	}

	private static String createDatabase(PostgreSQLContainer container, String name) {
		try (Connection connection = DriverManager.getConnection(container.getJdbcUrl(), container.getUsername(),
				container.getPassword()); Statement statement = connection.createStatement()) {
			statement.execute("create database " + name);
		}
		catch (SQLException e) {
			throw new IllegalStateException("테스트 데이터베이스를 만들지 못했습니다: " + name, e);
		}
		return "jdbc:postgresql://" + container.getHost() + ":"
				+ container.getMappedPort(PostgreSQLContainer.POSTGRESQL_PORT) + "/" + name;
	}

}
