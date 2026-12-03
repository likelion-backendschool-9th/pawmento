package com.pawmento.pet.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PetSpeciesCatalogTest {
	private static final Path FRONTEND_CATALOG = Path.of("frontend/features/pet/types/petSpecies.ts");
	private static final Pattern FRONTEND_CODE = Pattern.compile(
			"^\\s+([A-Z][A-Z_]*): (?:\"[^\"]+\"|null),$", Pattern.MULTILINE);

	@Test
	@DisplayName("#85-S18 서버 동물 종류 코드와 프론트 표시 목록의 코드가 일치한다")
	void frontendUsesSameCodesAsServer() throws IOException {
		Path root = Path.of("").toAbsolutePath();
		while (root != null && !Files.isRegularFile(root.resolve(FRONTEND_CATALOG))) {
			root = root.getParent();
		}
		assertThat(root).as("프론트 동물 종류 목록의 저장소 루트").isNotNull();
		String catalog = Files.readString(root.resolve(FRONTEND_CATALOG));
		var codes = FRONTEND_CODE.matcher(catalog).results().map(match -> match.group(1)).toList();
		assertThat(codes).containsExactlyInAnyOrderElementsOf(
				Arrays.stream(PetSpecies.values()).map(Enum::name).toList());
	}
}
