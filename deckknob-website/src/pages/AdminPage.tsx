import { Shield } from 'lucide-react';
import { useAuthStore } from '../stores/authStore';

export function AdminPage() {
  const user = useAuthStore((s) => s.user);
  if (user?.role !== 'admin') {
    return (
      <div className="mx-auto max-w-md p-6 text-center">
        <Shield className="mx-auto mb-3 h-10 w-10 text-[#FF453A]" />
        <h1 className="text-xl font-bold text-[#F0F0F5]">Restricted Area</h1>
        <p className="mt-1 text-sm text-[#8E8E9F]">Admin privileges are required to view this page.</p>
      </div>
    );
  }
  return (
    <div className="mx-auto max-w-3xl space-y-4 px-4 py-5">
      <h1 className="text-2xl font-extrabold text-[#F0F0F5]">Admin Console</h1>
      <div className="rounded-2xl border border-[#24242D] bg-[#141418] p-5 text-sm text-[#8E8E9F]">
        Authorized admin tools share the same Firestore security rules and Django permissions as Android.
      </div>
    </div>
  );
}
export default AdminPage;
