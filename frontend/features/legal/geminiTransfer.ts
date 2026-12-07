export const geminiRecipients = [
  "Google Cloud Korea LLC",
  "Google Asia Pacific Pte. Ltd.",
  "Google LLC",
] as const;

export const geminiTransferContact = "googlekrsupport@google.com";
export const geminiTransferCountries = "미국, 대만, 일본, 말레이시아, 싱가포르, 아일랜드, 네덜란드, 독일, 벨기에, 덴마크, 핀란드, 노르웨이, 영국, 칠레 및 그 밖에 Google 또는 그 대리인의 시설이 있는 나라";
export const geminiDataCenterLocationsUrl = "https://datacenters.google/locations/";

const sharedPostcardConsentNotice = {
  recipients: geminiRecipients,
  purpose: "엽서 그림 생성, Google의 오용 감시",
  items: "다이어리 글 또는 질문과 답변 글, 첫 사진, 추가 설명, 반려동물 종류",
  retention: "오용 감시 기록 55일",
};

export const postcardThirdPartyConsentNotice = {
  ...sharedPostcardConsentNotice,
  abuseMonitoring: "Google은 오용 감시를 위해 요청 내용과 결과를 55일 동안 보관해요. 이 자료는 정책 집행용 모델 학습에만 쓰이고, 안전 필터에 걸린 내용은 권한을 받은 Google 직원이 볼 수 있어요.",
  refusal: "동의하지 않을 수 있어요. 동의하지 않으면 AI 엽서를 만들 수 없어요",
};

export const postcardOverseasTransferConsentNotice = {
  ...sharedPostcardConsentNotice,
  contact: geminiTransferContact,
  countries: geminiTransferCountries,
  locationExplanation: "처리 지역은 Google이 정하므로 미리 특정할 수 없어요.",
  locationsUrl: geminiDataCenterLocationsUrl,
  timingAndMethod: "엽서를 요청할 때 네트워크로 보내요",
  refusal: "체크하지 않으면 보내지 않아요. 그러면 AI 엽서를 만들 수 없어요",
};
