import { useEffect, useMemo } from "react"
import { Routes, Route, Navigate } from "react-router-dom"
import { Toaster } from "sonner"
import { useAuthStore } from "@/features/auth/store/useAuthStore"
import { LoginPage } from "./features/auth/pages/LoginPage"
import { DashboardPage } from "./features/dashboard/pages/DashboardPage"
import { TodayPage } from "./features/today/pages/TodayPage"
import { MainLayout } from "./components/shared/layout/MainLayout"

// Inventory
import { InboundPage } from "./features/inventory/pages/InboundPage"
import { StockPage } from "./features/inventory/pages/StockPage"
import { DispatchPage } from "./features/inventory/pages/DispatchPage"

// Product Management
import { CategoriesPage } from "./features/product-management/pages/CategoriesPage"
import { ProductsPage } from "./features/product-management/pages/ProductsPage"
import { SuppliersPage } from "./features/product-management/pages/SuppliersPage"
import { CustomersPage } from "./features/product-management/pages/CustomersPage"

// Orders
import { RetailPage } from "./features/orders/pages/RetailPage"
import { WholesalePage } from "./features/orders/pages/WholesalePage"
import { ReturnsPage } from "./features/orders/pages/ReturnsPage"

// Cashflow
import { TransactionsPage } from "./features/cashflow/pages/TransactionsPage"
import { DebtPage } from "./features/cashflow/pages/DebtPage"
import { LedgerPage } from "./features/cashflow/pages/LedgerPage"

// Approvals
import PendingApprovalsPage from "./features/approvals/pages/PendingApprovalsPage"
import ApprovalHistoryPage from "./features/approvals/pages/ApprovalHistoryPage"

// Analytics
import { ForecastPage } from "./features/analytics/pages/ForecastPage"
import { RevenuePage } from "./features/analytics/pages/RevenuePage"
import { TopProductsPage } from "./features/analytics/pages/TopProductsPage"

// Settings
import { StoreInfoPage } from "./features/settings/pages/StoreInfoPage"
import { EmployeesPage } from "./features/settings/pages/EmployeesPage"
import { AlertSettingsPage } from "./features/settings/pages/AlertSettingsPage"
import { LogsPage } from "./features/settings/pages/LogsPage"
import { CustomBuilderPage } from "./features/custom-builder/pages/CustomBuilderPage"
import { CustomRuntimePage } from "./features/custom-builder/pages/CustomRuntimePage"
import { WarehouseLocationsPage } from "./features/inventory/pages/WarehouseLocationsPage"
import { ChatBotPage } from "./features/ai/pages/ChatBotPage"
import { AiUpgradePage } from "./features/ai/pages/AiUpgradePage"
import { RecommendationsPage } from "./features/recommendations/pages/RecommendationsPage"

import { PageTitleProvider } from "./context/PageTitleContext"
import { hasResumeSessionInSessionStorage } from "@/features/auth/lib/clientSessionResume"
import { RequireAuth, RequirePermission } from "@/features/auth/components/RouteGuard"

// Placeholder pages - TODO: Implement these
const PlaceholderPage = ({ title }: { title: string }) => (
  <div className="p-6">
    <h1 className="text-2xl font-medium text-slate-900 mb-4">{title}</h1>
    <p className="text-slate-600">Trang đang được phát triển...</p>
  </div>
)

/** Task101 — F5: đồng bộ user + claim `mp` từ sessionStorage. */
function AuthSessionHydration() {
  const hydrate = useAuthStore((s) => s.hydrateFromSession)
  useEffect(() => {
    hydrate()
  }, [hydrate])
  return null
}

/** `/` → `/dashboard` (Owner/Admin) hoặc `/today` (Staff) nếu còn phiên hợp lệ, không ép qua màn login. */
function RootEntryRedirect() {
  const role = useAuthStore((s) => s.user?.role)
  const to = useMemo(() => {
    if (!hasResumeSessionInSessionStorage()) return "/login"
    return role === "Owner" || role === "Admin" ? "/dashboard" : "/today"
  }, [role])
  return <Navigate to={to} replace />
}

function App() {
  return (
    <PageTitleProvider>
      <AuthSessionHydration />
      <Toaster position="top-right" richColors />
      <Routes>
        {/* Auth Routes (No Sidebar) */}
        <Route path="/login" element={<LoginPage />} />

        {/* Main Layout Routes (With Sidebar) */}
        <Route
          element={
            <RequireAuth>
              <MainLayout />
            </RequireAuth>
          }
        >
          {/* Dashboard */}
          <Route path="/today" element={<TodayPage />} />
          <Route
            path="/dashboard"
            element={
              <RequirePermission ownerOrAdmin title="Dashboard doanh thu & Lãi lỗ">
                <DashboardPage />
              </RequirePermission>
            }
          />

          {/* Inventory Routes */}
          <Route path="/inventory/stock" element={<StockPage />} />
          <Route path="/inventory/locations" element={<WarehouseLocationsPage />} />
          <Route path="/inventory/inbound" element={<InboundPage />} />
          <Route path="/inventory/dispatch" element={<DispatchPage />} />
          <Route path="/inventory/audit" element={<Navigate to="/inventory/stock" replace />} />

          {/* Products Routes */}
          <Route path="/products/categories" element={<CategoriesPage />} />
          <Route path="/products/list" element={<ProductsPage />} />
          <Route path="/products/suppliers" element={<SuppliersPage />} />
          <Route path="/products/customers" element={<CustomersPage />} />

          {/* Orders Routes */}
          <Route path="/orders/retail" element={<RetailPage />} />
          <Route path="/orders/wholesale" element={<WholesalePage />} />
          <Route path="/orders/returns" element={<ReturnsPage />} />

          {/* Recommendations Route */}
          <Route path="/recommendations" element={<RecommendationsPage />} />

          {/* Approvals */}
          <Route
            path="/approvals/pending"
            element={
              <RequirePermission perm="can_approve" title="Chờ phê duyệt">
                <PendingApprovalsPage />
              </RequirePermission>
            }
          />
          <Route
            path="/approvals/history"
            element={
              <RequirePermission perm="can_approve" title="Lịch sử phê duyệt">
                <ApprovalHistoryPage />
              </RequirePermission>
            }
          />

          {/* Cashflow Routes */}
          <Route
            path="/cashflow/transactions"
            element={
              <RequirePermission perm="can_view_finance" title="Giao dịch thu chi">
                <TransactionsPage />
              </RequirePermission>
            }
          />
          <Route path="/cashflow/debt" element={<DebtPage />} />
          <Route path="/cashflow/debts" element={<DebtPage />} />
          <Route
            path="/cashflow/ledger"
            element={
              <RequirePermission perm="can_view_finance" ownerOrAdmin title="Sổ cái tài chính">
                <LedgerPage />
              </RequirePermission>
            }
          />

          {/* Analytics Routes */}
          <Route
            path="/analytics/revenue"
            element={
              <RequirePermission perm="can_view_finance" title="Doanh thu & Lợi nhuận">
                <RevenuePage />
              </RequirePermission>
            }
          />
          <Route
            path="/analytics/top-products"
            element={
              <RequirePermission perm="can_view_finance" title="Sản phẩm bán chạy">
                <TopProductsPage />
              </RequirePermission>
            }
          />
          <Route
            path="/analytics/forecast"
            element={
              <RequirePermission perm="can_view_finance" title="Sức khỏe & Dự báo">
                <ForecastPage />
              </RequirePermission>
            }
          />

          {/* AI Tools Routes */}
          <Route path="/ai/chat" element={<ChatBotPage />} />
          <Route path="/ai/upgrade" element={<AiUpgradePage />} />

          {/* Custom Runtime Routes */}
          <Route path="/custom/:pageKey" element={<CustomRuntimePage />} />
          <Route path="/custom/:pageKey/:recordId" element={<CustomRuntimePage />} />

          {/* Settings Routes */}
          <Route
            path="/settings/store-info"
            element={
              <RequirePermission ownerOrAdmin title="Thông tin cửa hàng">
                <StoreInfoPage />
              </RequirePermission>
            }
          />
          <Route
            path="/settings/employees"
            element={
              <RequirePermission perm="can_manage_staff" title="Quản lý nhân viên">
                <EmployeesPage />
              </RequirePermission>
            }
          />
          <Route
            path="/settings/alerts"
            element={
              <RequirePermission perm="can_configure_alerts" title="Cấu hình cảnh báo">
                <AlertSettingsPage />
              </RequirePermission>
            }
          />
          <Route
            path="/settings/custom-builder"
            element={
              <RequirePermission perm="can_manage_custom_builder" title="Trình thiết kế dữ liệu">
                <CustomBuilderPage />
              </RequirePermission>
            }
          />
          <Route
            path="/settings/system-logs"
            element={
              <RequirePermission ownerOrAdmin title="Nhật ký hệ thống">
                <LogsPage />
              </RequirePermission>
            }
          />
        </Route>

        {/* Default and 404 Routes */}
        <Route path="/" element={<RootEntryRedirect />} />
        <Route path="*" element={
          <div className="min-h-screen flex items-center justify-center bg-slate-50 text-slate-500 font-medium">
            404 - Trang không tồn tại
          </div>
        } />
      </Routes>
    </PageTitleProvider>
  )
}

export default App
