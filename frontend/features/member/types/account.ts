export type Account = {
  id: string;
  email: string;
  nickname: string;
  // 같은 닉네임을 구분하는 숫자 4자리 태그. 서버 계정에는 있고, 데모 계정에는 없다 (#137, #446)
  tag?: string;
  role?: "USER" | "ADMIN";
  // 탭 안에서만 쓰는 데모 세션이 만든 계정이다. 서버 로그인 계정에는 없다.
  demo?: true;
  // 지금 버전 약관에 동의하지 않아 동의 화면을 거쳐야 한다. true일 때만 칸을 만든다 (#506-S5·S12, #446)
  consentRequired?: true;
  // 지금 버전 위치정보 이용약관에 동의하지 않았다. 산책 같은 위치 기능 전에 동의 시트를 띄운다. true일 때만 칸을 만든다 (#506-S13·S15)
  locationConsentRequired?: true;
  // 비밀번호 없이 소셜로만 가입했다. 탈퇴 창이 비밀번호 대신 가입 이메일로 본인 확인을 받는다. false일 때만 칸을 만든다 (#701-S3, #446)
  hasPassword?: false;
  // 지금 이용 정지 중이다. 끝나는 시각(UTC ISO-8601)과 회원에게 보이는 사유이고, 정지 중일 때만 칸을 만든다.
  // 마이페이지가 ‘이용 제한 중’ 카드를 그린다 (#1017-R7)
  suspension?: AccountSuspension;
};

export type AccountSuspension = { endsAt: string; reason: string };

export type Credentials = { email: string; password: string };

// 탈퇴 본인 확인. 비밀번호가 있으면 비밀번호, 소셜로만 가입했으면 가입 이메일 하나만 보낸다 (#155-S27)
export type WithdrawalConfirmation = { password: string } | { email: string };

// 탈퇴 요청. memberId는 창을 연 회원이고, 다른 탭에서 계정이 바뀌었으면 서버가 거절한다 (#155-S27, #798 리뷰)
export type WithdrawalRequest = { memberId: string; confirmation: WithdrawalConfirmation };

// 지금 세션이 어디서 왔는지. null은 아직 로그인하지 않았거나 확인 전이다
export type SessionSource = "http" | "demo" | null;

// 데모 여부는 이메일 모양이 아니라 인증 세션의 출처로 판단한다(데모 인증 저장소가 만든 계정에만 demo 표시가 있다).
// 일반 회원가입으로 만든 계정은 이메일이 @pawmento.local로 끝나도 데모가 아니다.
export function isDemoAccount(account: Account | null | undefined) {
  return account?.demo === true;
}

// 화면에 보이는 내 이름. 태그가 있으면 "다윗#0427"처럼 붙이고, 없으면(데모 계정) 닉네임만 쓴다 (docs/member/account-tag.md, #446)
export function displayName(account: Pick<Account, "nickname" | "tag">) {
  return account.tag ? `${account.nickname}#${account.tag}` : account.nickname;
}

// 비밀번호를 바꿀 수 있는 계정이다. 소셜로만 가입한 회원은 비밀번호를 만들 수 없어 변경 메뉴를 숨긴다 (#891-S1)
// hasPassword는 소셜 전용일 때만 false로 들어오고, 비밀번호가 있는 계정과 데모 계정에는 없다
export function canChangePassword(account: Pick<Account, "hasPassword" | "demo">) {
  return account.hasPassword !== false;
}
