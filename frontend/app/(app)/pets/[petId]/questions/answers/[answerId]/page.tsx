"use client";
import { usePet } from "@/features/pet/hooks/PetContext";
import { useJournalItem } from "@/features/diary/hooks/JournalContext";
import { notFound, redirect } from "next/navigation";
export default function Page() {
  const pet = usePet();
  const record = useJournalItem();
  if (record.kind !== "QUESTION_ANSWER") notFound();
  redirect(`/pets/${pet.id}/questions/prompts/${record.promptId}`);
}
