package com.pawmento.pet.domain;

import java.time.LocalDate;

import com.pawmento.pet.domain.exception.InvalidPetProfileException;
import com.pawmento.pet.domain.exception.PetOwnershipViolationException;
import com.pawmento.pet.domain.exception.InvalidStoredBirthInformationException;
import com.pawmento.pet.domain.exception.InvalidStoredSpeciesInformationException;

import lombok.Getter;

// 반려동물 프로필. Spring·JPA를 모른다. 생성·수정·모드 규칙을 여기서 지킨다
@Getter
public class Pet {

	private Long id;
	private Long ownerMemberId;
	private String name;
	private String tag;
	private PetSpecies species;
	private String customSpeciesName;
	private String breed;
	private LocalDate birthday;
	// 정확한 날짜가 없을 때만 저장한다.
	private Integer birthYear;
	private Integer birthMonth;
	private Long profilePhotoAssetId;
	private PetMode mode;
	// 낙관적 잠금용. DB에서 읽은 버전을 저장까지 그대로 나른다
	private Long version;

	private Pet(Long ownerMemberId, String name, String tag, PetSpecies species, String breed, LocalDate birthday,
			PetMode mode) {
		this.ownerMemberId = ownerMemberId;
		this.name = name;
		this.tag = tag;
		this.species = species;
		this.breed = breed;
		this.birthday = birthday;
		this.mode = mode;
	}

	public static Pet create(Long ownerMemberId, String name, String tag, PetSpecies species, String breed,
			LocalDate birthday, LocalDate today) {
		return create(ownerMemberId, name, tag, species, breed, birthday, null, today);
	}

	public static Pet create(Long ownerMemberId, String name, String tag, PetSpecies species, String breed,
			LocalDate birthday, Integer birthYear, LocalDate today) {
		return create(ownerMemberId, name, tag, species, breed, birthday, birthYear, null, null, today);
	}

	public static Pet create(Long ownerMemberId, String name, String tag, PetSpecies species, String breed,
			LocalDate birthday, Integer birthYear, Integer birthMonth, String birthPrecision, LocalDate today) {
		return create(ownerMemberId, name, tag, species, breed, birthday, birthYear, birthMonth, birthPrecision, today, null);
	}

	public static Pet create(Long ownerMemberId, String name, String tag, PetSpecies species, String breed,
			LocalDate birthday, Integer birthYear, Integer birthMonth, String birthPrecision, LocalDate today,
			String customSpeciesName) {
		String trimmedName = requireName(name);
		requireOwner(ownerMemberId);
		requireTag(tag);
		requireSpecies(species);
		String speciesName = normalizeSpeciesName(species, customSpeciesName);
		requireBirthInformation(birthday, birthYear, birthMonth, birthPrecision, today);
		Pet pet = new Pet(ownerMemberId, trimmedName, tag, species, normalizeBreed(breed), birthday, PetMode.ACTIVE);
		pet.birthYear = birthday == null ? birthYear : null;
		pet.birthMonth = birthMonth;
		pet.customSpeciesName = speciesName;
		return pet;
	}

	// 기존 날짜는 보존하고, 복원 시 저장 형태의 불변 조건만 검사한다.
	public static Pet restore(Long id, Long ownerMemberId, String name, String tag, PetSpecies species, String breed,
			LocalDate birthday, PetMode mode, Long version) {
		return restore(id, ownerMemberId, name, tag, species, breed, birthday, mode, version, null);
	}

	public static Pet restore(Long id, Long ownerMemberId, String name, String tag, PetSpecies species, String breed,
			LocalDate birthday, PetMode mode, Long version, Long profilePhotoAssetId) {
		return restore(id, ownerMemberId, name, tag, species, breed, birthday, mode, version, profilePhotoAssetId, null);
	}

	public static Pet restore(Long id, Long ownerMemberId, String name, String tag, PetSpecies species, String breed,
			LocalDate birthday, PetMode mode, Long version, Long profilePhotoAssetId, Integer birthYear) {
		return restore(id, ownerMemberId, name, tag, species, breed, birthday, mode, version,
				profilePhotoAssetId, birthYear, null);
	}

	public static Pet restore(Long id, Long ownerMemberId, String name, String tag, PetSpecies species, String breed,
			LocalDate birthday, PetMode mode, Long version, Long profilePhotoAssetId, Integer birthYear,
			Integer birthMonth) {
		return restore(id, ownerMemberId, name, tag, species, breed, birthday, mode, version,
				profilePhotoAssetId, birthYear, birthMonth, null);
	}

	public static Pet restore(Long id, Long ownerMemberId, String name, String tag, PetSpecies species, String breed,
			LocalDate birthday, PetMode mode, Long version, Long profilePhotoAssetId, Integer birthYear,
			Integer birthMonth, String customSpeciesName) {
		if ((birthday != null && birthYear != null)
				|| (birthMonth != null && (birthday != null || birthYear == null || birthMonth < 1 || birthMonth > 12))) {
			throw new InvalidStoredBirthInformationException();
		}
		if (!hasValidSpeciesName(species, customSpeciesName)) {
			throw new InvalidStoredSpeciesInformationException();
		}
		Pet pet = new Pet(ownerMemberId, name, tag, species, breed, birthday, mode);
		pet.birthYear = birthYear;
		pet.birthMonth = birthMonth;
		pet.customSpeciesName = customSpeciesName;
		pet.id = id;
		pet.version = version;
		pet.profilePhotoAssetId = profilePhotoAssetId;
		return pet;
	}

	// null인 항목은 바꾸지 않는다. 비운 품종은 빈 문자열로 보낸다
	public void edit(String name, PetSpecies species, String breed, LocalDate birthday, LocalDate today) {
		edit(name, species, breed, birthday, null, today);
	}

	public void edit(String name, PetSpecies species, String breed, LocalDate birthday, Integer birthYear, LocalDate today) {
		edit(name, species, breed, birthday, birthYear, null, null, today);
	}

	public void edit(String name, PetSpecies species, String breed, LocalDate birthday, Integer birthYear,
			Integer birthMonth, String birthPrecision, LocalDate today) {
		edit(name, species, breed, birthday, birthYear, birthMonth, birthPrecision, today, null);
	}

	public void edit(String name, PetSpecies species, String breed, LocalDate birthday, Integer birthYear,
			Integer birthMonth, String birthPrecision, LocalDate today, String customSpeciesName) {
		// 동물 종류를 생략한 수정은 기존 값을 유지하므로 직접 입력 이름만 받을 수 없다.
		if (species == null && customSpeciesName != null) {
			throw InvalidPetProfileException.invalidCustomSpeciesName();
		}
		String speciesName = species == null ? null : normalizeSpeciesName(species, customSpeciesName);
		// 기존 요청이 응답의 1900년 이전 연도를 재전송하면 저장된 생일을 보존한다.
		boolean keepsLegacyBirthday = birthMonth == null
				&& (birthPrecision == null || (birthday != null && "DAY".equals(birthPrecision)))
				&& isSameLegacyBirthday(birthday, birthYear);
		requireBirthInformation(birthday, keepsLegacyBirthday ? null : birthYear, birthMonth, birthPrecision, today);
		boolean changesBirthInformation = birthday != null || birthMonth != null || birthPrecision != null
				|| (birthYear != null && !birthYear.equals(effectiveBirthYear()));
		if (name != null) {
			this.name = requireName(name);
		}
		if (species != null) {
			this.species = species;
			this.customSpeciesName = speciesName;
		}
		if (breed != null) {
			this.breed = normalizeBreed(breed);
		}
		if (changesBirthInformation) {
			this.birthday = birthday;
			this.birthYear = birthday == null ? birthYear : null;
			this.birthMonth = birthMonth;
		}
	}

	private boolean isSameLegacyBirthday(LocalDate birthday, Integer birthYear) {
		return this.birthday != null && birthYear != null && birthYear < 1900
				&& this.birthday.getYear() == birthYear && (birthday == null || this.birthday.equals(birthday));
	}

	public Integer effectiveBirthMonth() {
		if (birthday == null) {
			return birthMonth;
		}
		return birthday.getMonthValue();
	}

	public String birthPrecision() {
		return resolveBirthPrecision(birthday, birthYear, birthMonth);
	}

	private static String resolveBirthPrecision(LocalDate birthday, Integer birthYear, Integer birthMonth) {
		if (birthday != null) {
			return "DAY";
		}
		if (birthMonth != null) {
			return "MONTH";
		}
		return birthYear == null ? null : "YEAR";
	}

	public Integer effectiveBirthYear() {
		if (birthday == null) {
			return birthYear;
		}
		return birthday.getYear();
	}

	public Integer ageByYear(LocalDate today) {
		Integer year = effectiveBirthYear();
		return year == null ? null : today.getYear() - year;
	}

	private static void requireBirthInformation(LocalDate birthday, Integer birthYear, Integer birthMonth,
			String birthPrecision, LocalDate today) {
		if ((birthMonth != null && (birthday != null || birthYear == null))
				|| (birthPrecision != null && !birthPrecision.equals(resolveBirthPrecision(birthday, birthYear, birthMonth)))) {
			throw InvalidPetProfileException.inconsistentBirthPrecision();
		}
		requireBirthdayNotFuture(birthday, today);
		if (birthYear != null) {
			if (birthYear < 1900 || birthYear > today.getYear()) {
				throw InvalidPetProfileException.invalidBirthYear();
			}
			if (birthday != null && birthday.getYear() != birthYear) {
				throw InvalidPetProfileException.inconsistentBirthYear();
			}
		}
		if (birthMonth != null && (birthMonth < 1 || birthMonth > 12
				|| (birthYear == today.getYear() && birthMonth > today.getMonthValue()))) {
			throw InvalidPetProfileException.invalidBirthMonth();
		}
	}

	public void changeProfilePhoto(Long assetId) {
		this.profilePhotoAssetId = assetId;
	}

	public void changeMode(PetMode mode) {
		if (mode == null) {
			throw InvalidPetProfileException.invalidMode();
		}
		this.mode = mode;
	}

	public void requireOwnedBy(Long memberId) {
		if (!ownedBy(memberId)) {
			throw new PetOwnershipViolationException();
		}
	}

	public void changeOwner(Long newOwnerMemberId, String tag) {
		requireOwner(newOwnerMemberId);
		requireTag(tag);
		this.ownerMemberId = newOwnerMemberId;
		this.tag = tag;
	}

	public boolean ownedBy(Long memberId) {
		return ownerMemberId.equals(memberId);
	}

	private static void requireOwner(Long ownerMemberId) {
		if (ownerMemberId == null) {
			throw InvalidPetProfileException.missingOwner();
		}
	}

	private static String requireName(String name) {
		if (name == null || name.isBlank()) {
			throw InvalidPetProfileException.invalidName();
		}
		String trimmed = name.strip();
		if (trimmed.isEmpty() || trimmed.length() > 20) {
			throw InvalidPetProfileException.invalidName();
		}
		return trimmed;
	}

	private static void requireTag(String tag) {
		if (tag == null || tag.isBlank()) {
			throw InvalidPetProfileException.missingTag();
		}
	}

	private static String normalizeSpeciesName(PetSpecies species, String customSpeciesName) {
		String trimmed = customSpeciesName == null ? null
				: customSpeciesName.replaceAll("^[\\p{Zs}\\uFEFF]+|[\\p{Zs}\\uFEFF]+\\z", "");
		if (!hasValidSpeciesName(species, trimmed)) {
			throw InvalidPetProfileException.invalidCustomSpeciesName();
		}
		return trimmed;
	}

	private static boolean hasValidSpeciesName(PetSpecies species, String customSpeciesName) {
		if (species != PetSpecies.CUSTOM) {
			return customSpeciesName == null;
		}
		return customSpeciesName != null && customSpeciesName.codePointCount(0, customSpeciesName.length()) <= 100
				&& customSpeciesName.codePoints().anyMatch(code -> !Character.isSpaceChar(code) && code != 0xFEFF)
				&& customSpeciesName.codePoints().noneMatch(code -> Character.isISOControl(code)
						|| code == 0x2028 || code == 0x2029);
	}

	private static void requireSpecies(PetSpecies species) {
		if (species == null) {
			throw InvalidPetProfileException.invalidSpecies();
		}
	}

	private static void requireBirthdayNotFuture(LocalDate birthday, LocalDate today) {
		if (birthday != null && birthday.isAfter(today)) {
			throw InvalidPetProfileException.futureBirthday();
		}
	}

	private static String normalizeBreed(String breed) {
		if (breed == null || breed.isBlank()) {
			return null;
		}
		return breed.strip();
	}

}
