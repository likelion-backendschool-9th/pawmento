// 개인정보 처리방침. 개인정보보호법 제30조에 따라 누구나 볼 수 있게 공개한다 (#506 작업 순서 6-4)
// 가입 때 받는 동의(privacyConsent.ts)와 다른 문서다. 동의 항목이 아니라 서버 버전이 없고, 바뀌면 version과 시행일을 올린다
// 12/10 첫 공개 배포 전이고 개발 서버만 운영해 version 1 본문을 고쳤다(#942, #782, #703, #892 선례).
import {
  geminiDataCenterLocationsUrl, geminiRecipients, geminiTransferContact, geminiTransferCountries,
  postcardOverseasTransferConsentNotice, postcardThirdPartyConsentNotice,
} from "./geminiTransfer.ts";
import { LEGAL_CONTACT_EMAIL, LEGAL_EFFECTIVE_DATE, LEGAL_OPERATOR, type LegalDocument } from "./legalDocument.ts";
import { PROCESSOR_ROWS } from "./privacyConsent.ts";

const geminiRecipientNames = geminiRecipients.join(", ");

export const PRIVACY_POLICY: LegalDocument = {
  title: "PawMento 개인정보 처리방침",
  version: 1,
  announcedOn: LEGAL_EFFECTIVE_DATE,
  effectiveOn: LEGAL_EFFECTIVE_DATE,
  sections: [
    {
      title: "안내",
      blocks: [
        {
          kind: "paragraph",
          text: `${LEGAL_OPERATOR}(이하 "운영자")은 「개인정보 보호법」에 따라 PawMento(포멘토) 이용자의 개인정보를 보호하고 관련 고충을 빠르게 처리하기 위해 이 처리방침을 공개합니다.`,
        },
      ],
    },
    {
      title: "제1조(개인정보의 처리 목적)",
      blocks: [
        { kind: "paragraph", text: "운영자는 다음 목적으로만 개인정보를 처리하고, 목적이 바뀌면 미리 알리고 필요한 동의를 받습니다." },
        {
          kind: "list",
          items: [
            "회원 가입과 관리: 본인 확인, 로그인, 이메일 인증, 비밀번호 재설정, 탈퇴와 계정 복구",
            "서비스 제공: 반려동물 프로필, 다이어리·질문 답변·사진·음성 기록, 가족과 함께 보기, 커뮤니티, 엽서",
            "위치기반서비스: 산책 기록, 다이어리 위치, 정보 지도의 내 위치(위치정보 이용약관에 동의한 경우)",
            "요청한 AI 기능 제공: 회원이 고른 기록으로 엽서 그림 만들기",
            "신고 처리와 부정 이용 방지, 분쟁 대응",
            "서비스 보안과 장애 대응(접속 기록)",
          ],
        },
      ],
    },
    {
      title: "제2조(처리하는 개인정보 항목과 보유기간)",
      blocks: [
        {
          kind: "table",
          head: ["구분", "항목", "보유기간"],
          rows: [
            ["가입(필수)", "이메일, 비밀번호(암호화), 닉네임, 4자리 태그", "탈퇴 후 30일 보관 뒤 파기"],
            ["소셜 가입", "구글·카카오·네이버의 회원 식별값, 이메일, 이름, 구글 연결 해제용 토큰(암호화)", "탈퇴 후 30일 보관 뒤 파기(구글은 연결을 끊고 파기)"],
            [
              "서비스 이용",
              "반려동물 정보, 다이어리, 질문 답변, 사진·음성, 엽서, 커뮤니티 글과 이미지, 커뮤니티 댓글(본문, 작성자 닉네임과 4자리 태그, 회원 번호(작성자가 탈퇴하면 숨김), 작성 시각, 수정 여부)",
              "탈퇴 후 30일 보관 뒤 파기. 가족이 있는 반려동물 프로필은 가족에게 넘어가 남고, 탈퇴한 회원의 작성물은 파기. 직접 지운 댓글도 작성자 탈퇴 후 30일까지 본문을 서버에 보관. 지운 글에 달린 댓글도 글 작성자나 댓글 작성자가 탈퇴한 뒤 30일까지 보관",
            ],
            [
              "서비스 이용",
              "좋아요·북마크 기록(누른 글, 누른 시각)",
              "누른 회원 탈퇴 후 30일 보관 뒤 파기. 그 회원의 글에 남은 다른 회원의 기록과 지운 글에 남은 기록도 글 작성자가 탈퇴한 뒤 30일까지 보관",
            ],
            ["위치정보(선택 동의)", "산책 경로의 위도·경도와 측정 시각, 다이어리 위치, 다이어리 사진의 촬영 위치와 그 주소", "위치정보 이용약관 제5조에 따름"],
            ["AI 기능 요청", "회원이 고른 자기 기록의 사진·글, 회원이 덧붙인 추가 설명, 반려동물 종류", "결과물은 회원이 지우거나 탈퇴 후 30일 뒤 파기. 원본 사진 복사본은 그림을 만든 뒤 바로 파기. 외부 AI 서비스(Google Gemini API)는 오용 감시를 위해 55일 동안 보관 뒤 삭제(제공사 정책)"],
            ["신고(보관본)", "신고 당시 게시물 보관본(제목·본문·이미지)", "처리 후 1년 뒤 파기. 게시물 작성자가 탈퇴하면 30일 보관이 끝날 때 먼저 파기"],
            ["신고(상세 사유)", "신고할 때 쓴 상세 사유(선택, 기타 사유는 필수)", "처리 후 1년 뒤 파기"],
            ["신고(기록)", "신고한 회원, 신고 시각, 사유, 처리 결과", "서비스를 운영하는 동안 보관. 신고한 회원의 계정이 삭제되면 그 회원을 알아볼 수 있는 정보는 남지 않음"],
            ["자동 수집", "접속 기록(IP 주소, 접속 시각, 요청 경로, 브라우저 정보)", "3개월 보관 뒤 파기"],
          ],
        },
        {
          kind: "paragraph",
          text: '로그인한 회원 중 반려동물이 있는 회원과 관리자만 댓글 본문, 작성자 닉네임과 4자리 태그, 회원 번호, 작성 시각, 수정 여부를 볼 수 있습니다. 탈퇴 후 30일 동안 댓글은 기존 공개 범위에서 계속 보입니다. 이 기간에는 댓글 작성자를 "탈퇴한 회원"으로 표시하고 4자리 태그와 회원 번호는 숨깁니다.',
        },
        {
          kind: "paragraph",
          text: "다른 법령에 따라 보관해야 하는 정보는 그 법령이 정한 기간 동안만 따로 보관합니다.",
        },
      ],
    },
    {
      title: "제3조(개인정보의 파기 절차와 방법)",
      blocks: [
        {
          kind: "paragraph",
          text: "① 보유기간이 끝나거나 처리 목적을 이룬 개인정보는 지체 없이 파기합니다. 탈퇴한 회원의 정보는 30일 보관이 끝나면 자동으로 파기합니다.",
        },
        {
          kind: "paragraph",
          text: "② 전자 파일은 되살릴 수 없는 방법으로 지우고, 서버에 저장한 사진·음성 파일도 함께 지웁니다. 종이 문서로는 개인정보를 처리하지 않습니다.",
        },
        {
          kind: "paragraph",
          text: "③ 30일이 지나면 탈퇴한 회원이 쓴 댓글을 직접 지운 것까지 모두 지우고, 탈퇴한 회원의 글에 달린 다른 회원의 댓글도 글과 함께 지웁니다. 탈퇴한 회원의 좋아요·북마크 기록과, 그 회원의 글에 남은 다른 회원의 좋아요·북마크 기록도 지웁니다.",
        },
      ],
    },
    {
      title: "제4조(개인정보의 제3자 제공)",
      blocks: [
        {
          kind: "paragraph",
          text: "운영자는 이용자의 동의가 있거나 법령에 특별한 규정이 있는 경우에만 개인정보를 제3자에게 제공합니다. 같은 반려동물의 가족에게 기록을 보여 주는 것은 이용자가 가족으로 초대하거나 초대를 수락한 회원에게만 합니다.",
        },
        {
          kind: "paragraph",
          text: "운영자는 회원이 AI 엽서를 요청할 때마다 제3자 제공 동의를 받습니다.",
        },
        {
          kind: "table",
          head: ["제공받는 자", "제공 목적", "제공 항목", "보유 및 이용기간"],
          rows: [[
            geminiRecipientNames,
            postcardThirdPartyConsentNotice.purpose,
            postcardThirdPartyConsentNotice.items,
            postcardThirdPartyConsentNotice.retention,
          ]],
        },
        { kind: "paragraph", text: postcardThirdPartyConsentNotice.abuseMonitoring },
        { kind: "paragraph", text: postcardThirdPartyConsentNotice.refusal },
      ],
    },
    {
      title: "제5조(개인정보 처리의 위탁과 외부 서비스)",
      blocks: [
        { kind: "paragraph", text: "운영자는 서비스를 제공하기 위해 다음 곳에 개인정보 처리를 맡기거나 정보를 보냅니다." },
        { kind: "table", head: ["받는 곳", "보내는 정보", "목적"], rows: PROCESSOR_ROWS },
      ],
    },
    {
      title: "제5조의2(개인정보의 국외 이전)",
      blocks: [
        {
          kind: "table",
          head: [
            "관련 근거", "이전하는 개인정보 항목", "이전 국가", "이전 시기 및 방법", "이전받는 자", "개인정보 이용 목적", "보유 및 이용 기간",
          ],
          rows: [[
            "별도 동의(제28조의8 제1항 제1호)",
            postcardOverseasTransferConsentNotice.items,
            `${geminiTransferCountries}. ${postcardOverseasTransferConsentNotice.locationExplanation} Google 데이터센터 위치 ${geminiDataCenterLocationsUrl}`,
            postcardOverseasTransferConsentNotice.timingAndMethod,
            `${geminiRecipientNames} (${geminiTransferContact})`,
            postcardOverseasTransferConsentNotice.purpose,
            postcardOverseasTransferConsentNotice.retention,
          ]],
        },
        { kind: "paragraph", text: postcardOverseasTransferConsentNotice.refusal },
      ],
    },
    {
      title: "제6조(이용자의 권리와 행사 방법)",
      blocks: [
        {
          kind: "paragraph",
          text: "① 이용자는 언제든지 자기 개인정보의 열람, 정정, 삭제, 처리정지를 요구하고 동의를 철회할 수 있습니다.",
        },
        {
          kind: "list",
          items: [
            "닉네임 등 내 정보 확인과 수정, 탈퇴: 앱의 더보기 > 내 정보 관리",
            `위치정보 이용 동의 철회와 저장된 위치 삭제 요청: 앱의 문의하기 또는 제9조의 문의처(${LEGAL_CONTACT_EMAIL})`,
            `그 밖의 요구: 제9조의 문의처(${LEGAL_CONTACT_EMAIL})`,
          ],
        },
        {
          kind: "paragraph",
          text: "② 법정대리인이나 위임을 받은 사람을 통해서도 권리를 행사할 수 있습니다. 운영자는 요청한 사람이 본인이거나 정당한 대리인인지 확인한 뒤 법령에 따라 처리합니다.",
        },
      ],
    },
    {
      title: "제7조(만 14세 미만 아동)",
      blocks: [
        { kind: "paragraph", text: "PawMento는 만 14세 이상만 가입할 수 있고, 만 14세 미만 아동의 개인정보를 수집하지 않습니다." },
      ],
    },
    {
      title: "제8조(개인정보의 안전성 확보 조치)",
      blocks: [
        {
          kind: "list",
          items: [
            "비밀번호는 되돌릴 수 없는 방식(BCrypt)으로 암호화해 저장하고, 구글 연결 해제용 토큰도 암호화해 저장합니다.",
            "서비스와 주고받는 모든 정보는 암호화된 연결(HTTPS)로 보냅니다.",
            "로그인 쿠키는 스크립트가 읽을 수 없게(HttpOnly) 설정합니다.",
            "관리자 기능은 권한이 있는 운영자만 쓸 수 있게 제한합니다.",
          ],
        },
      ],
    },
    {
      title: "제9조(쿠키와 브라우저 저장소)",
      blocks: [
        {
          kind: "paragraph",
          text: "① 운영자는 로그인을 유지하기 위해 쿠키를 씁니다. 광고나 이용 분석을 위한 쿠키는 쓰지 않습니다.",
        },
        {
          kind: "table",
          head: ["이름", "목적", "보관 기간"],
          rows: [
            ["ACCESS_TOKEN", "로그인 유지", "1시간(로그아웃하면 지움)"],
            ["MEMBER_RESTORE", "탈퇴한 계정을 30일 안에 복구할 때 본인 확인", "최대 10분(복구 마감이 더 빠르면 그때까지)"],
          ],
        },
        {
          kind: "paragraph",
          text: "② 최근 검색어, 마지막으로 고른 반려동물, 산책 끝내기 제안에 쓰는 집 위치, 첫 방문 안내를 봤는지 같은 편의 정보는 이용자의 브라우저 저장소에만 두고 운영자 서버로 보내지 않습니다.",
        },
        {
          kind: "paragraph",
          text: "③ 이용자는 브라우저 설정에서 쿠키와 저장소를 지우거나 막을 수 있습니다. 다만 로그인 쿠키를 막으면 로그인이 필요한 기능을 쓸 수 없습니다.",
        },
      ],
    },
    {
      title: "제10조(개인정보 보호책임자와 문의처)",
      blocks: [
        {
          kind: "table",
          head: ["항목", "내용"],
          rows: [
            ["개인정보 보호 담당", LEGAL_OPERATOR],
            ["문의 이메일", LEGAL_CONTACT_EMAIL],
          ],
        },
        {
          kind: "paragraph",
          text: "개인정보 열람 청구와 개인정보 처리에 관한 문의, 불만, 피해 구제 요청은 위 문의처로 받고 지체 없이 답합니다.",
        },
      ],
    },
    {
      title: "제11조(권익 침해 구제 방법)",
      blocks: [
        { kind: "paragraph", text: "개인정보 침해에 대한 상담이나 구제가 필요하면 다음 기관에 문의할 수 있습니다." },
        {
          kind: "list",
          items: [
            "개인정보분쟁조정위원회: 국번 없이 1833-6972 (www.kopico.go.kr)",
            "개인정보침해신고센터: 국번 없이 118 (privacy.kisa.or.kr)",
            "대검찰청: 국번 없이 1301 (www.spo.go.kr)",
            "경찰청: 국번 없이 182 (ecrm.police.go.kr)",
          ],
        },
      ],
    },
    {
      title: "제12조(처리방침의 변경)",
      blocks: [
        {
          kind: "paragraph",
          text: "이 처리방침을 바꾸면 바꾸는 내용과 시행일을 시행 7일 전부터 서비스 안에 알립니다. 이용자에게 불리한 변경은 30일 전부터 알립니다.",
        },
      ],
    },
  ],
};
