package com.pawmento.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AliasFor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.diary.application.port.out.CheckDiaryPetAccessPort;
import com.pawmento.diary.application.port.out.DiaryMapPort;
import com.pawmento.diary.application.port.out.DiaryMediaPort;
import com.pawmento.diary.application.port.out.LoadDiaryEntryPort;
import com.pawmento.diary.application.port.out.LocationDisclosureGatePort;
import com.pawmento.family.application.port.out.DeletePetInviteCodesByIssuerPort;
import com.pawmento.family.application.port.out.LoadPetFamilyMemberPort;
import com.pawmento.garden.application.port.out.PickRandomIndexPort;
import com.pawmento.map.application.port.out.LoadStaticMapPort;
import com.pawmento.map.application.port.out.DiaryLocationStorePort;
import com.pawmento.map.application.port.out.LoadLocalDataPort;
import com.pawmento.map.application.port.out.LoadPlaceDataAsOfPort;
import com.pawmento.map.application.port.out.LoadRoadAddressPort;
import com.pawmento.map.application.port.out.LoadShelterDataPort;
import com.pawmento.map.application.port.out.LoadWalkPointsPort;
import com.pawmento.media.application.port.out.ReadMediaFilePort;
import com.pawmento.media.application.port.out.StoreMediaLocationPort;
import com.pawmento.member.application.port.in.GetMemberUseCase;
import com.pawmento.member.application.port.out.BackgroundTaskPort;
import com.pawmento.member.application.port.out.LoadSocialProfilePort;
import com.pawmento.member.application.port.out.SendVerificationMailPort;
import com.pawmento.member.application.service.MemberTagGenerator;
import com.pawmento.member.application.service.VerificationCodes;
import com.pawmento.pet.application.port.in.LockPetOwnerUseCase;
import com.pawmento.pet.application.port.out.HasPetRecordsPort;
import com.pawmento.pet.application.port.out.LoadPetPort;
import com.pawmento.pet.application.port.out.LockPetPort;
import com.pawmento.pet.application.port.out.PetProfilePhotoMediaPort;
import com.pawmento.postcard.application.port.out.GeneratePostcardImagePort;
import com.pawmento.postcard.application.port.out.LoadPostcardPolicyPort;
import com.pawmento.postcard.application.port.out.SavePostcardPort;
import com.pawmento.question.application.port.out.CheckQuestionPetAccessPort;
import com.pawmento.question.application.port.out.LoadQuestionPromptHistoryPort;
import com.pawmento.question.application.port.out.LoadQuestionsPort;
import com.pawmento.question.application.port.out.QuestionAnswerStorePort;
import com.pawmento.question.application.port.out.QuestionMediaPort;
import com.pawmento.question.application.port.out.QuestionProgressStorePort;
import com.pawmento.question.application.port.out.SaveQuestionPort;
import com.pawmento.question.application.port.out.UpdateQuestionPort;
import com.pawmento.report.application.port.out.HoldReportTargetAuthorPort;
import com.pawmento.report.application.port.out.LoadLatestReportPort;
import com.pawmento.report.application.port.out.LoadReportTargetPort;

/** 테스트용 데이터베이스와 시계, 공통 spy 빈을 사용하는 Spring 통합 테스트 설정이다. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@SpringBootTest(properties = {
		"pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.media.worker.enabled=false",
		"pawmento.postcard.worker.enabled=false"
})
@Import({TestcontainersConfiguration.class, TestClockConfiguration.class})
@ExtendWith(TestClockResetExtension.class)
@MockitoSpyBean(types = {
		BackgroundTaskPort.class,
		CheckDiaryPetAccessPort.class,
		CheckQuestionPetAccessPort.class,
		DeletePetInviteCodesByIssuerPort.class,
		DiaryLocationStorePort.class,
		DiaryMapPort.class,
		DiaryMediaPort.class,
		GeneratePostcardImagePort.class,
		GetMemberUseCase.class,
		HasPetRecordsPort.class,
		HoldReportTargetAuthorPort.class,
		JavaMailSender.class,
		LoadDiaryEntryPort.class,
		LoadLatestReportPort.class,
		LoadLocalDataPort.class,
		LoadPetFamilyMemberPort.class,
		LoadPetPort.class,
		LoadPlaceDataAsOfPort.class,
		LoadPostPort.class,
		LoadPostcardPolicyPort.class,
		LoadQuestionPromptHistoryPort.class,
		LoadQuestionsPort.class,
		LoadReportTargetPort.class,
		LoadRoadAddressPort.class,
		LoadShelterDataPort.class,
		LoadSocialProfilePort.class,
		LoadStaticMapPort.class,
		LoadWalkPointsPort.class,
		LocationDisclosureGatePort.class,
		LockPetOwnerUseCase.class,
		LockPetPort.class,
		MemberTagGenerator.class,
		PetProfilePhotoMediaPort.class,
		PickRandomIndexPort.class,
		QuestionAnswerStorePort.class,
		QuestionMediaPort.class,
		QuestionProgressStorePort.class,
		ReadMediaFilePort.class,
		SavePostcardPort.class,
		SaveQuestionPort.class,
		SendVerificationMailPort.class,
		StoreMediaLocationPort.class,
		UpdateQuestionPort.class,
		VerificationCodes.class
})
public @interface PawmentoSpringTest {

	@AliasFor(annotation = SpringBootTest.class)
	SpringBootTest.WebEnvironment webEnvironment() default SpringBootTest.WebEnvironment.MOCK;

}
