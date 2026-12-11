import type { ReactNode } from "react"
import { Navigate, useNavigate } from "react-router-dom"
import { ShieldAlert } from "lucide-react"
import { Button } from "@/components/ui/button"
import { useAuthStore } from "@/features/auth/store/useAuthStore"
import type { MenuPermissions } from "@/features/auth/types/menuPermissions"
import { hasResumeSessionInSessionStorage } from "@/features/auth/lib/clientSessionResume"

export function RequireAuth({ children }: { children: ReactNode }) {
  const isAuthenticated = useAuthStore((s) => s.isAuthenticated)
  const hasResume = hasResumeSessionInSessionStorage()

  if (!isAuthenticated && !hasResume) {
    return <Navigate to="/login" replace />
  }

  return <>{children}</>
}

interface RequirePermissionProps {
  children: ReactNode
  perm?: keyof MenuPermissions
  ownerOrAdmin?: boolean
  title?: string
}

export function RequirePermission({
  children,
  perm,
  ownerOrAdmin = false,
  title = "Không có quyền truy cập",
}: RequirePermissionProps) {
  const navigate = useNavigate()
  const role = useAuthStore((s) => s.user?.role)
  const menuPermissions = useAuthStore((s) => s.menuPermissions)

  const isOwnerOrAdmin = role === "Owner" || role === "Admin"
  const hasPerm = perm ? Boolean(menuPermissions?.[perm]) : true
  const allowed = (!ownerOrAdmin || isOwnerOrAdmin) && hasPerm

  if (!allowed) {
    return (
      <div className="p-4 md:p-6 lg:p-8 flex flex-col items-center justify-center min-h-[50vh] gap-4 text-center">
        <div className="rounded-full bg-amber-50 p-4 border border-amber-100">
          <ShieldAlert className="h-10 w-10 text-amber-700" aria-hidden />
        </div>
        <div className="max-w-md space-y-2">
          <h1 className="text-xl font-semibold text-slate-900">{title}</h1>
          <p className="text-sm text-slate-600">
            Tài khoản hiện tại không có quyền truy cập chức năng này. Vui lòng liên hệ Chủ cửa hàng nếu cần cấp quyền.
          </p>
        </div>
        <Button type="button" className="h-10" onClick={() => navigate("/today")}>
          Về trang Hôm nay
        </Button>
      </div>
    )
  }

  return <>{children}</>
}
