import { demoCommunityFeed, demoFeedVisitor } from "../mocks/demoFeed.ts";
import { createQuestionWriteApi } from "../features/question/api/questionWriteApi.ts";
import { createQuestionReadApi } from "../features/question/api/questionReadApi.ts";
import { createGardenMemoryApi } from "../features/garden/api/gardenMemoryApi.ts";
import { createId } from "../lib/id.ts";
import { createApiClient, type ApiError } from "../lib/http/apiClient.ts";
import { consentPath } from "../features/member/consent.ts";
import {
  assertDevelopmentMockAllowed,
  isDevelopmentMockRequested,
} from "../mocks/setup.ts";
import { SharedWorkspaceRepository } from "../mocks/handlers/SharedWorkspaceRepository.ts";
import { BrowserLifeRepository } from "../mocks/handlers/BrowserLifeRepository.ts";
import { DemoPostcardGenerator } from "../mocks/handlers/DemoPostcardGenerator.ts";
import { PoolQuestionRepository } from "../mocks/handlers/PoolQuestionRepository.ts";
import { createLifeUseCases } from "../mocks/handlers/lifeUseCases.ts";

import { createWorkspaceUseCases } from "../mocks/handlers/workspaceUseCases.ts";
import { BrowserWorkspaceRepository } from "../mocks/handlers/BrowserWorkspaceRepository.ts";
import { createMemberSession } from "../features/member/session.ts";
import { createMemberApi } from "../features/member/api/memberApi.ts";
import { createFeedApi } from "../features/mypage/api/feedApi.ts";
import { DemoAuthRepository } from "../mocks/handlers/DemoAuthRepository.ts";
import { createDiaryWriteApi } from "../features/diary/api/diaryWriteApi.ts";
import { createMediaUploadApi } from "../features/media/api/mediaUploadApi.ts";
import { createDiaryLocationApi } from "../features/diary/api/diaryLocationApi.ts";
import { createDiaryReadApi } from "../features/diary/api/diaryReadApi.ts";
import { createPostcardApi } from "../features/postcard/api/postcardApi.ts";
import { createAccessiblePetApi } from "../features/pet/api/accessiblePetApi.ts";
import { createPetSelectionApi } from "../features/pet/api/petSelectionApi.ts";
import { createPetApi } from "../features/pet/api/petApi.ts";
import { createPetManagementApi } from "../features/pet/api/petManagementApi.ts";
import { createFamilyApi } from "../features/family/api/familyApi.ts";
import { createPostApi } from "../features/community/api/postApi.ts";
import { createCommentApi } from "../features/community/api/commentApi.ts";
import { createReportApi } from "../features/report/api/reportApi.ts";
import { createInquiryApi } from "../features/inquiry/api/inquiryApi.ts";
import { createAdminNoticeApi } from "../features/notice/api/adminNoticeApi.ts";
import { createNoticeApi } from "../features/notice/api/noticeApi.ts";
import { createAdminReportApi } from "../features/admin/api/adminReportApi.ts";
import { createAdminMetricsApi } from "../features/admin/api/adminMetricsApi.ts";
import { createAdminMemberApi } from "../features/admin/api/adminMemberApi.ts";
import { createAdminQuestionApi } from "../features/question/api/adminQuestionApi.ts";
import { createAdminInquiryApi } from "../features/inquiry/api/adminInquiryApi.ts";
import { createMapPinApi } from "../features/map/api/mapPinApi.ts";
import { createPlaceApi } from "../features/map/api/placeApi.ts";
import { selectPlaceRepository } from "../features/map/placeSource.ts";
import { createWalkApi } from "../features/map/api/walkApi.ts";
import { createWalkActivityApi } from "../features/map/api/walkActivityApi.ts";
import { createWalkHistoryApi } from "../features/map/api/walkHistoryApi.ts";
import { createMapSource } from "../features/map/source.ts";
import { createWalkSession } from "../features/map/walkSession.ts";
import { DemoMapPinRepository } from "../mocks/handlers/DemoMapPinRepository.ts";
import { DemoPlaceRepository } from "../mocks/handlers/DemoPlaceRepository.ts";
import { createEmailVerificationApi } from "../features/member/api/emailVerificationApi.ts";
import { ServerEmailVerification } from "../features/member/emailVerification.ts";
import { DemoEmailVerification } from "../mocks/handlers/DemoEmailVerification.ts";
import { createDemoOnboarding } from "../mocks/handlers/demoOnboarding.ts";
import { searchDemoLocations } from "../mocks/fixtures/demoLocationSearch.ts";
import { DemoWalkRepository } from "../mocks/handlers/DemoWalkRepository.ts";

export { demoFamilyPetSample, demoPetSamples } from "../mocks/fixtures/demoPets.ts";
export { demoDiarySamples } from "../mocks/fixtures/demoDiaries.ts";
export { demoQuestionInputs } from "../mocks/fixtures/demoQuestions.ts";

// 어떤 API든 403 CONSENT_REQUIRED를 받으면 동의 화면으로 보낸다. 동의 화면에서는 다시 보내지 않는다 (#506-S12)
function goToConsent(error: ApiError) {
  if (error.code !== "CONSENT_REQUIRED" || typeof window === "undefined") return;
  const { pathname, search } = window.location;
  if (pathname === "/consent") return;
  window.location.assign(consentPath(pathname + search));
}

export function createDependencies() {
  // 개발용 목업을 운영 빌드에서 켜면 거부한다. 반려동물 id·세션 분기와 데모로 시작하기는 그대로다.
  assertDevelopmentMockAllowed();
  const http = createApiClient({ onError: goToConsent });
  const lifeRepository = new BrowserLifeRepository();
  // 데모 산책 기록과 날짜별 보기가 같은 메모리를 보도록 한 곳에서 만든다
  const demoWalks = new DemoWalkRepository();
  const memoryPins = createMapPinApi(http);
  const walkApi = createWalkApi(http);
  const mapSource = createMapSource({
    pins: memoryPins,
    walks: walkApi,
    history: createWalkHistoryApi(http),
    demoPins: new DemoMapPinRepository(),
    demoWalks,
  });
  const runtime = {
    id: () => createId(),
    now: () => new Date().toISOString(),
  };
  const life = createLifeUseCases(lifeRepository, new DemoPostcardGenerator(), runtime);
  const workspace = createWorkspaceUseCases(
    new SharedWorkspaceRepository(new BrowserWorkspaceRepository(), lifeRepository),
    runtime,
    new PoolQuestionRepository(lifeRepository),
  );
  return {
    life,
    workspace,
    onboardingPreview: createDemoOnboarding(workspace, life),
    emailVerificationPreview: { createSession: () => new DemoEmailVerification() },
    emailVerification: { createSession: () => new ServerEmailVerification(createEmailVerificationApi(http)) },
    passwordResetVerification: {
      createSession: () => new ServerEmailVerification(createEmailVerificationApi(http, Date.now, "PASSWORD_RESET")),
    },
    auth: createMemberSession(http, new DemoAuthRepository()),
    member: createMemberApi(http),
    feed: createFeedApi(http),
    diaryRead: createDiaryReadApi(http),
    memoryPins,
    walkActivities: createWalkActivityApi(http),
    postcards: createPostcardApi(http),
    questionRead: createQuestionReadApi(http),
    // 정원 나비 무작위 기억(#692-R4). 서버 세션의 정원에서 나비를 누를 때만 부른다
    gardenMemory: createGardenMemoryApi(http),
    questionWrite: createQuestionWriteApi(http),
    diaryLocation: createDiaryLocationApi(http),
    mediaUpload: createMediaUploadApi(http),
    questionMediaUpload: createMediaUploadApi(http, "QUESTION_ANSWER_ATTACHMENT"),
    postMediaUpload: createMediaUploadApi(http, "COMMUNITY_POST_ATTACHMENT"),
    // 피드 프로필·커버 사진(#1096). 서버 세션의 내 피드 프로필 수정에서만 부른다
    profileMediaUpload: createMediaUploadApi(http, "MEMBER_PROFILE"),
    diaryWrite: createDiaryWriteApi(http),
    pets: createPetApi(http),
    accessiblePets: createAccessiblePetApi(http),
    // 계정 공통 마지막 선택(#626). 서버 세션의 선택 복원·저장에만 쓴다
    petSelection: createPetSelectionApi(http),
    petManagement: createPetManagementApi(http),
    family: createFamilyApi(http),
    // 커뮤니티 글·댓글 API. 데모 계정이면 selectCommunitySource가 life를 고른다(#104-S9)
    posts: createPostApi(http),
    comments: createCommentApi(http),
    reports: createReportApi(http),
    // 문의하기와 내 문의 내역(#956). 서버 세션의 /inquiry에서만 부른다
    inquiries: createInquiryApi(http),
    // 회원 공지 목록(#1065). 서버 세션의 /notices에서만 부른다
    notices: createNoticeApi(http),
    // 관리자 신고 목록(#666). 서버 세션의 /admin/reports에서만 부른다
    adminReports: createAdminReportApi(http),
    // 관리자 가입·첫 기록 집계(#752). 서버 세션의 /admin 운영 현황에서만 부른다
    adminMetrics: createAdminMetricsApi(http),
    // 관리자 질문 원본(#750). 서버 세션의 /admin/questions에서만 부른다
    adminQuestion: createAdminQuestionApi(http),
    // 관리자 회원 기본 조회(#665). 서버 세션의 /admin/members에서만 부른다
    adminMembers: createAdminMemberApi(http),
    // 관리자 문의 목록·상세·답변(#956). 서버 세션의 /admin/inquiries에서만 부른다
    adminInquiries: createAdminInquiryApi(http),
    // 관리자 공지 목록·쓰기·고치기·지우기(#1065). 서버 세션의 /admin/notices에서만 부른다
    adminNotices: createAdminNoticeApi(http),
    feedPreview: { visitor: demoFeedVisitor, list: demoCommunityFeed },
    walk: {
      ...createWalkSession(mapSource.walk),
      current: walkApi.current,
      setPaused: (walkId: string, paused: boolean, version: number) =>
        walkId.startsWith("demo-walk-")
          ? demoWalks.setPaused(walkId, paused, version)
          : walkApi.setPaused(walkId, paused, version),
    },
    walkHistory: mapSource.walkHistory,
    map: mapSource.map,
    // 위치 선택의 예시 검색도 이곳에서만 연결한다. 서버 계정에서는 화면이 호출하지 않는다.
    locationSearch: { searchDemo: searchDemoLocations },
    // 정보 지도의 장소. 목업을 명시적으로 켰을 때만 예시 장소를 보이고, 그 밖에는 서버를 부른다(#172-S19)
    places: selectPlaceRepository({
      mockRequested: isDevelopmentMockRequested(),
      server: createPlaceApi(http),
      demo: new DemoPlaceRepository(),
    }),
  };
}
export type Dependencies = ReturnType<typeof createDependencies>;
