package com.pawmento.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;

import com.pawmento.support.PawmentoSpringTest;

class SharedSpringTestContextArchitectureTest {

	private static final Set<String> SEPARATE_CONTEXT_TESTS = Set.of(
			// 스키마 이관 테스트는 각자 이관 전 스키마와 데이터를 준비한다.
			"com.pawmento.diary.adapter.out.persistence.DiaryTitleSchemaUpgradeTest",
			"com.pawmento.map.adapter.out.persistence.DiaryLocationSchemaUpgradeTest",
			"com.pawmento.media.adapter.out.persistence.MediaFilesRetentionSchemaUpgradeTest",
			"com.pawmento.pet.adapter.out.persistence.PetBirthYearSchemaUpgradeTest",
			"com.pawmento.pet.adapter.out.persistence.PetBreedSchemaUpgradeTest",
			"com.pawmento.pet.adapter.out.persistence.PetProfilePhotoSchemaUpgradeTest",
			"com.pawmento.pet.adapter.out.persistence.PetSpeciesSchemaUpgradeTest",
			"com.pawmento.postcard.adapter.out.persistence.PostcardSchemaUpgradeTest",
			// 외부 실연동은 실제 공공데이터 서버와 지도 동기화에 필요한 빈만 사용한다.
			"com.pawmento.map.adapter.out.publicdata.PublicDataLiveSyncTest");

	@Test
	@DisplayName("#353-S5 공통 어노테이션 없이 @SpringBootTest를 쓴 테스트 클래스가 없다")
	void springBootTestsUseSharedContext() throws IOException {
		var tests = findSpringBootTests().stream().filter(type -> !isFixture(type));

		assertThat(violations(tests))
				.as("@PawmentoSpringTest가 빠진 테스트 클래스")
				.isEmpty();
	}

	@Test
	@DisplayName("#353-S5 공통 어노테이션 없이 직접 또는 메타 어노테이션으로 @SpringBootTest를 붙인 클래스는 이름과 함께 걸린다")
	void reportsClassesMissingSharedContext() throws IOException {
		var candidates = findSpringBootTests();

		assertThat(candidates).extracting(Class::getName)
				.contains(DirectSpringBootTest.class.getName(), ComposedSpringBootTest.class.getName(),
						SharedContextTest.class.getName())
				.containsAll(SEPARATE_CONTEXT_TESTS)
				.doesNotContain(PawmentoSpringTest.class.getName(), SeparateSpringTest.class.getName());
		var fixturesAndExceptions = candidates.stream()
				.filter(type -> isFixture(type) || SEPARATE_CONTEXT_TESTS.contains(type.getName()));
		assertThat(violations(fixturesAndExceptions)).containsExactlyInAnyOrder(
				DirectSpringBootTest.class.getName(), ComposedSpringBootTest.class.getName());
	}

	private static List<Class<?>> findSpringBootTests() throws IOException {
		var resources = new PathMatchingResourcePatternResolver();
		var metadata = new CachingMetadataReaderFactory(resources);
		var springBootTest = new AnnotationTypeFilter(SpringBootTest.class, true);
		var candidates = new ArrayList<Class<?>>();
		for (var resource : resources.getResources("classpath*:com/pawmento/**/*.class")) {
			var reader = metadata.getMetadataReader(resource);
			var type = reader.getClassMetadata();
			if (!type.isInterface() && springBootTest.match(reader, metadata)) {
				candidates.add(ClassUtils.resolveClassName(type.getClassName(), resources.getClassLoader()));
			}
		}
		return candidates;
	}

	private static List<String> violations(Stream<Class<?>> springBootTests) {
		return springBootTests
				.filter(type -> !SEPARATE_CONTEXT_TESTS.contains(type.getName()))
				.filter(type -> !AnnotatedElementUtils.hasAnnotation(type, PawmentoSpringTest.class))
				.map(Class::getName)
				.sorted()
				.toList();
	}

	private static boolean isFixture(Class<?> type) {
		return type.getName().startsWith(SharedSpringTestContextArchitectureTest.class.getName() + "$");
	}

	@SpringBootTest
	class DirectSpringBootTest {
	}

	@Target(ElementType.TYPE)
	@Retention(RetentionPolicy.RUNTIME)
	@SpringBootTest
	@interface SeparateSpringTest {
	}

	@SeparateSpringTest
	static class ComposedSpringBootTest {
	}

	@PawmentoSpringTest
	static class SharedContextTest {
	}

}
