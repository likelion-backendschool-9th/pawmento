"use client";
import {
  createContext,
  useContext,
  useEffect,
  useState,
  useSyncExternalStore,
} from "react";
import type { Account, SessionSource } from "../features/member/types/account";
import type { Workspace } from "../features/shell/types/workspace";
import {
  createDependencies,
  demoQuestionInputs,
  demoDiarySamples,
  demoFamilyPetSample,
  demoPetSamples,
  type Dependencies,
} from "./composition";
import { createSessionEntry } from "../features/member/utils/sessionEntry";
import { createPetSelectionHint } from "../features/pet/utils/petSelectionHint";
import { today } from "../lib/date";
type Context = {
  dependencies: Dependencies;
  account: Account | null;
  sessionSource: SessionSource;
  sessionReady: boolean;
  sessionGeneration: number;
  isHttpSessionCurrent: (accountId: string, generation: number) => boolean;
  sessionError: string;
  recoveryAction: "session" | "sign-out";
  retrySession: () => Promise<void>;
  // 세션을 다시 시작하지 않고 계정만 다시 읽는다 (#629 리뷰)
  reloadAccount: () => Promise<void>;
  invalidateSession: () => void;
  state: Workspace;
  loading: boolean;
  error: string;
  refresh: (account?: Account) => Promise<void>;
  authenticate: (account: Account) => Promise<void>;
  startDemo: () => Promise<void>;
  addDemoQuestions: (petId: string) => Promise<void>;
  signOut: () => Promise<void>;
  notify: (message: string) => void;
};
const AppContext = createContext<Context | null>(null);
export function AppProvider({ children }: { children: React.ReactNode }) {
  const [dependencies] = useState(createDependencies);
  const [entry] = useState(() => createSessionEntry(dependencies));
  const { account, sessionSource, sessionReady, sessionGeneration, sessionError, recoveryAction, state, loading, error } =
    useSyncExternalStore(entry.subscribe, entry.getSnapshot, entry.getSnapshot);
  const [message, notify] = useState("");
  const { refresh, authenticate } = entry;
  const startDemo = () => entry.startDemo(async (isCurrent) => {
    const current = await dependencies.auth.startDemo();
    if (!isCurrent()) return null;
    const existing = await dependencies.workspace.load(current.id);
    if (!isCurrent()) return null;
    if (!existing.pets.length) {
      const pet = await dependencies.workspace.savePet(current.id, {
        name: "보리",
        species: "DOG",
        birthday: "2021-04-12",
        photoUrl: "reference:portrait",
      });
      for (const sample of demoDiarySamples) {
        if (!isCurrent()) return null;
        const date = new Date(`${today()}T12:00:00+09:00`);
        date.setUTCDate(date.getUTCDate() - sample.days);
        await dependencies.workspace.diary.save(current.id, {
          petId: pet.id,
          recordedDate: date.toISOString().slice(0, 10),
          title: sample.title,
          body: sample.body,
          photoUrl: sample.photoUrl,
          authorName: current.nickname,
        });
      }
    }
    if (!isCurrent()) return null;
    // 기본 체험 계정에만 추가하고, 다시 들어와도 같은 샘플을 중복 생성하지 않는다.
    if (current.id === "demo") {
      const before = await dependencies.workspace.load(current.id);
      const selected = before.selectedPetId;
      try {
        for (const sample of demoPetSamples) {
          if (!isCurrent()) return null;
          if (before.pets.some(p => p.name === sample.name && p.species === sample.species && p.birthday === sample.birthday && p.photoUrl === sample.photoUrl)) continue;
          const { mode, ...input } = sample;
          const added = await dependencies.workspace.savePet(current.id, input);
          if (!isCurrent()) return null;
          await dependencies.workspace.changeMode(current.id, added.id, mode);
        }
        if (!isCurrent()) return null;
        const { ownerId, pet: familyPetInput } = demoFamilyPetSample;
        const ownerWorkspace = await dependencies.workspace.load(ownerId);
        if (!isCurrent()) return null;
        const familyPet = ownerWorkspace.pets.find((pet) => pet.ownerId === ownerId)
          ?? await dependencies.workspace.savePet(ownerId, familyPetInput);
        if (!isCurrent()) return null;
        await dependencies.life.seedDemoFamilyMember(ownerId, familyPet.id, current.nickname);
      } catch {
        notify("일부 데모 친구를 추가하지 못했어요. 기존 기록은 그대로 열 수 있어요.");
      } finally {
        if (selected && isCurrent()) await dependencies.workspace.selectPet(current.id, selected);
      }
    }
    if (!isCurrent()) return null;
    const seeded = await dependencies.workspace.load(current.id);
    if (!isCurrent()) return null;
    const demoPet =
      seeded.pets.find((pet) => pet.id === seeded.selectedPetId) ??
      seeded.pets[0];
    if (demoPet) {
      try {
        await dependencies.workspace.seedDemoAnswers(
          current.id,
          demoQuestionInputs(
            demoPet,
            seeded.questionAnswers,
            today(),
            seeded.questionPrompts,
          ),
        );
      } catch {
        // Optional preview samples must not block access to an existing workspace at quota.
        notify(
          "일부 데모 샘플을 추가하지 못했어요. 기존 기록은 그대로 열 수 있어요.",
        );
      }
    }
    return current;
  });
  const addDemoQuestions = async (petId: string) => {
    if (sessionSource !== "demo" || account?.id !== "demo")
      throw Error("데모 계정에서만 샘플을 추가할 수 있어요.");
    const current = await dependencies.workspace.load(account.id);
    const pet = current.pets.find((item) => item.id === petId);
    if (!pet || pet.accessRole === "VIEWER")
      throw Error("기록을 추가할 수 없어요.");
    const inputs = demoQuestionInputs(
      pet,
      current.questionAnswers,
      today(),
      current.questionPrompts,
    );
    await dependencies.workspace.seedDemoAnswers(account.id, inputs);
    await refresh();
    notify(
      inputs.length
        ? "데모 질문과 답변을 추가했어요."
        : "이미 데모 질문과 답변이 있어요.",
    );
  };
  const signOut = async () => {
    await entry.signOut();
    notify("로그아웃했어요.");
  };
  useEffect(() => {
    const hint = createPetSelectionHint(() => window.localStorage);
    let previousHttpAccount: string | null = null;
    const unsubscribe = entry.subscribe(() => {
      const next = entry.getSnapshot();
      if (!next.sessionReady || (next.sessionError && next.recoveryAction !== "sign-out")) return;
      const nextHttpAccount = next.sessionSource === "http" ? next.account?.id ?? null : null;
      if (previousHttpAccount && previousHttpAccount !== nextHttpAccount) hint.clear(previousHttpAccount);
      previousHttpAccount = nextHttpAccount;
    });
    void entry.restore();
    return () => { unsubscribe(); entry.cancel(); };
  }, [entry]);
  useEffect(() => {
    if (process.env.NODE_ENV === "production" && "serviceWorker" in navigator) {
      void navigator.serviceWorker.register("/service-worker.js").catch(() => undefined);
    }
  }, []);
  useEffect(() => {
    if (!message) return;
    const timer = setTimeout(() => notify(""), 6000);
    return () => clearTimeout(timer);
  }, [message]);
  return (
    <AppContext.Provider
      value={{
        dependencies,
        account,
        sessionSource,
        sessionReady,
        sessionGeneration,
        isHttpSessionCurrent: entry.isHttpSessionCurrent,
        sessionError,
        recoveryAction,
        retrySession: entry.restore,
        reloadAccount: entry.reloadAccount,
        invalidateSession: entry.invalidateSession,
        state,
        loading,
        error,
        refresh,
        authenticate,
        startDemo,
        addDemoQuestions,
        signOut,
        notify,
      }}
    >
      {children}
      {message && (
        <div className="toast" role="status">
          {message}
          <button aria-label="알림 닫기" onClick={() => notify("")}>
            ×
          </button>
        </div>
      )}
    </AppContext.Provider>
  );
}
export function useApp() {
  const context = useContext(AppContext);
  if (!context) throw Error("AppProvider is required");
  return context;
}
