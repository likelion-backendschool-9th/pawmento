"use client";
import Link from "next/link";
import { useState } from "react";
import { useRouter } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import { WithdrawalDialog } from "@/features/member/components/WithdrawalDialog";
import { SocialAccountsSection } from "@/features/member/components/SocialAccountsSection";
import { canChangePassword } from "@/features/member/types/account";
import { SettingsHeading } from "./SettingsHeading";
import s from "./SettingsPages.module.css";

export function AccountScreen() {
  const app = useApp();
  const router = useRouter();
  const account = app.account!;
  const demo = app.sessionSource === "demo";
  const [gps, setGps] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function logout() {
    setBusy(true);
    setError("");
    try {
      await app.signOut();
      router.push("/");
    } catch (cause) {
      setError(
        cause instanceof Error ? cause.message : "로그아웃하지 못했어요.",
      );
    } finally {
      setBusy(false);
    }
  }
  async function withdrawDemo() {
    if (!confirm("이 체험 계정과 직접 작성한 기록을 삭제할까요?")) return;
    setBusy(true);
    setError("");
    try {
      await app.dependencies.workspace.clear(account.id);
      await app.dependencies.life.withdrawActor({
        id: account.id,
        name: account.nickname,
        isAdmin: account.role === "ADMIN",
      });
      await app.dependencies.auth.withdraw();
      await app.signOut();
      router.push("/");
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "처리하지 못했어요.");
    } finally {
      setBusy(false);
    }
  }
  return (
    <div className={s.accountPage}>
      <SettingsHeading label="ACCOUNT SETTINGS" title="내 계정 설정" />
      <div className={s.list}>
        {/* 로그인 방법: 소셜 계정 연결·해제. 데모 계정은 서버가 없어 보이지 않는다 (#927) */}
        {!demo && <SocialAccountsSection />}
        <div className={s.row}>
          <Icon name="gps" size={20} />
          <span className={s.rowCopy}>GPS</span>
          <button
            type="button"
            role="switch"
            aria-label="GPS"
            aria-checked={gps}
            disabled={!demo || busy}
            className={s.switch}
            onClick={() => setGps((value) => !value)}
          />
        </div>
        {/* 소셜로만 가입한 회원은 비밀번호를 만들 수 없어 메뉴를 보이지 않는다 (#891-S1) */}
        {canChangePassword(account) && (
          <Link
            href={demo ? "/reset-password?preview=1" : "/reset-password"}
            className={s.row}
          >
            <Icon name="lock" size={20} />
            <span>비밀번호 변경</span>
            <Icon name="chevron" size={16} />
          </Link>
        )}
        <button
          type="button"
          className={s.row}
          disabled={busy}
          onClick={() => void logout()}
        >
          <Icon name="logout" size={20} />
          <span>로그아웃</span>
          <Icon name="chevron" size={16} />
        </button>
      </div>
      <div className={s.dangerPanel}>
        {demo ? (
          <button
            type="button"
            className={s.row}
            disabled={busy}
            onClick={() => void withdrawDemo()}
          >
            <Icon name="trash" size={20} />
            <span>회원 탈퇴</span>
          </button>
        ) : (
          <WithdrawalDialog triggerClassName={s.row} triggerIcon={<Icon name="trash" size={20} />} withPets />
        )}
      </div>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
    </div>
  );
}
