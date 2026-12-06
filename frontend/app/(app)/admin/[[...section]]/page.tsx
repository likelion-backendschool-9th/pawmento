import { AdminWorkspace } from "@/features/admin/components/AdminWorkspace";

export default async function Page({ params }: { params: Promise<{ section?: string[] }> }) {
  const { section } = await params;
  return <AdminWorkspace pathname={section?.length ? "/admin/unavailable" : "/admin"} />;
}
