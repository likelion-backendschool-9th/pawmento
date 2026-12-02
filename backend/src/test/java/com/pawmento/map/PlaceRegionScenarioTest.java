package com.pawmento.map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.media.adapter.out.storage.VolumeMediaUploadAdapter;
import com.pawmento.support.SignUpTokens;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
		"pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.map.regions.boundary-version=test-202607" })
@AutoConfigureMockMvc
class PlaceRegionScenarioTest {

	private static final String AREA = "?minLatitude=37&minLongitude=126&maxLatitude=38&maxLongitude=128&categories=HOSPITAL";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private SignUpTokens signUpTokens;

	// 지도 API 시나리오는 Linux 미디어 볼륨 없이 실제 PostgreSQL만 사용한다.
	@MockitoBean
	private VolumeMediaUploadAdapter mediaStorage;

	@Test
	@DisplayName("#492-S1 현재 버전 지역명과 누락 시 503을 확인한다. #427-S1 핀 제한 전 집계와 페이지도 확인한다")
	void returnsOnlyCurrentVersionNamesAndKeepsPinLimit() throws Exception {
		String email = UUID.randomUUID() + "@example.com";
		String signup = """
				{"email":"%s","password":"correct-password","nickname":"보호자","verificationToken":"%s"}
				""".formatted(email, signUpTokens.issue(email));
		mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content(signup))
			.andExpect(status().isCreated());
		var cookie = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","password":"correct-password"}
					""".formatted(email)))
			.andExpect(status().isOk()).andReturn().getResponse().getCookie(AccessTokenCookie.NAME);
		jdbc.update("""
				insert into places (category, source_id, name, latitude, longitude, open24h, created_at, updated_at)
				select 'HOSPITAL', 'region-s1-' || n, '병원 ' || n, 37.5, 127, false, now(), now()
				from generate_series(1, 502) as n
				""");
		jdbc.update("""
				insert into place_region_assignments
				(boundary_version, place_id, latitude, longitude, province_code, district_code, neighborhood_code)
				select 'test-202607', id, latitude, longitude, '11', '11110',
				       case when source_id = 'region-s1-1' then '11110101' else '11200101' end
				from places where source_id in ('region-s1-1', 'region-s1-2')
				""");
		var district = "/api/v1/maps/places/regions" + AREA + "&level=DISTRICT";
		var unclassified = "/api/v1/maps/places/regions/unclassified" + AREA;
		jdbc.update("insert into published_place_boundaries (boundary_version) values ('old-version')");
		mvc.perform(get(district).cookie(cookie)).andExpect(status().isServiceUnavailable());
		mvc.perform(get(unclassified + "&level=DISTRICT&page=1&limit=10").cookie(cookie))
			.andExpect(status().isServiceUnavailable());
		jdbc.update("insert into published_place_boundaries (boundary_version) values ('test-202607')");
		jdbc.update("""
				insert into place_region_names (boundary_version, code, name)
				values ('old-version', '11110', '이전 버전 이름')
				""");
		mvc.perform(get(district).cookie(cookie)).andExpect(status().isServiceUnavailable());
		jdbc.update("""
				insert into place_region_names (boundary_version, code, name)
				values ('test-202607', '11', '서울특별시'), ('test-202607', '11110', '종로구'),
				       ('test-202607', '11110101', '청운동')
				""");
		mvc.perform(get("/api/v1/maps/places/regions" + AREA + "&level=BOGUS").cookie(cookie))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").isString());
		mvc.perform(get("/api/v1/maps/places" + AREA).cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.places.length()").value(500))
			.andExpect(jsonPath("$.truncated").value(true));
		mvc.perform(get("/api/v1/maps/places/regions" + AREA + "&level=DISTRICT").cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.boundaryVersion").value("test-202607"))
			.andExpect(jsonPath("$.result.regions[0].name").value("종로구"))
			.andExpect(jsonPath("$.result.regions[0].counts.HOSPITAL").value(2))
			.andExpect(jsonPath("$.result.unclassified.HOSPITAL").value(500));
		mvc.perform(get("/api/v1/maps/places/regions" + AREA + "&level=NEIGHBORHOOD").cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.regions[0].counts.HOSPITAL").value(1))
			.andExpect(jsonPath("$.result.unclassified.HOSPITAL").value(501));
		mvc.perform(get(unclassified + "&level=NEIGHBORHOOD&page=6&limit=100")
			.cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.result.total").value(501))
			.andExpect(jsonPath("$.result.places.length()").value(1));
	}

}
