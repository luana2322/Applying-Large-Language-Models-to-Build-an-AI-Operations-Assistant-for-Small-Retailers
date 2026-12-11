import { render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { describe, expect, it, vi, beforeEach } from "vitest"
import { RequirePermission } from "./RouteGuard"

let mockRole: "Owner" | "Admin" | "Staff" = "Staff"
let mockPerms: Record<string, boolean> = {
  can_view_dashboard: true,
  can_view_finance: false,
  can_manage_staff: false,
}

vi.mock("@/features/auth/store/useAuthStore", () => ({
  useAuthStore: (selector: (state: unknown) => unknown) =>
    selector({
      isAuthenticated: true,
      user: { role: mockRole },
      menuPermissions: mockPerms,
    }),
}))

describe("RequirePermission", () => {
  beforeEach(() => {
    mockRole = "Staff"
    mockPerms = {
      can_view_dashboard: true,
      can_view_finance: false,
      can_manage_staff: false,
    }
  })

  it("blocks Staff from ownerOrAdmin routes", () => {
    render(
      <MemoryRouter>
        <RequirePermission ownerOrAdmin title="Dashboard doanh thu & Lãi lỗ">
          <div>Secret Dashboard</div>
        </RequirePermission>
      </MemoryRouter>,
    )
    expect(screen.queryByText("Secret Dashboard")).not.toBeInTheDocument()
    expect(screen.getByText("Dashboard doanh thu & Lãi lỗ")).toBeInTheDocument()
  })

  it("allows Owner on ownerOrAdmin + finance routes", () => {
    mockRole = "Owner"
    mockPerms.can_view_finance = true
    render(
      <MemoryRouter>
        <RequirePermission ownerOrAdmin perm="can_view_finance" title="Sổ cái tài chính">
          <div>Ledger Content</div>
        </RequirePermission>
      </MemoryRouter>,
    )
    expect(screen.getByText("Ledger Content")).toBeInTheDocument()
  })
})
