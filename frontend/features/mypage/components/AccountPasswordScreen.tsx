"use client";

import { redirect } from "next/navigation";
import { useApp } from "@/app/AppProvider";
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
    <div className={s.accountPage}>
      <SettingsHeading label="PASSWORD" title="비밀번호 변경" />
      <section className={s.passwordPanel} aria-label="비밀번호 변경 양식">
        <p>
          {demo ? "이 탭에서 가입한 데모 계정의 비밀번호를 변경해요."
            : "내 계정 이메일로 인증번호를 보내 드려요."}
        </p>
        {demo ? <DemoPasswordResetForm key={accountKey} accountEmail={account.email} />
          : <PasswordResetForm key={accountKey} signedInEmail={account.email} settings />}
      </section>
    </div>
  );
}
