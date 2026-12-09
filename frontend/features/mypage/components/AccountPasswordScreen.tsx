"use client";

import Link from "next/link";
import { redirect } from "next/navigation";
import { useApp } from "@/app/AppProvider";
import { Icon } from "@/components/Icon";
import authStyles from "@/features/member/components/AuthScreen.module.css";
import { DemoPasswordResetForm, PasswordResetForm } from "@/features/member/components/ResetPasswordScreen";
import { canChangePassword } from "@/features/member/types/account";
import { SettingsHeading } from "./SettingsHeading";
import s from "./SettingsPages.module.css";

export function AccountPasswordScreen() {
  const { account, sessionSource } = useApp();
  if (!account) return null;
  if (!canChangePassword(account)) redirect("/account");

  const demo = sessionSource === "demo";
  const accountKey = `${account.id}:${account.email}`;
  return (
    <div className={`${s.settingsSection} ${s.accountPage}`}>
      <Link href="/account" className={s.back}>
        <span><Icon name="chevron" size={16} /></span>
        계정 설정으로
      </Link>
      <SettingsHeading label="PASSWORD" title="비밀번호 변경" />
      <section className={s.passwordForm} aria-label="비밀번호 변경 양식">
        {demo && <p>이 탭에서 가입한 데모 계정의 비밀번호를 변경해요.</p>}
        {demo
          ? <DemoPasswordResetForm key={accountKey} accountEmail={account.email} className={authStyles.settingsReset} />
          : <PasswordResetForm key={accountKey} signedInEmail={account.email} className={authStyles.settingsReset} />}
      </section>
    </div>
  );
}
