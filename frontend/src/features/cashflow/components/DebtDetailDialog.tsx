import React, { useState, useEffect, useRef } from "react"
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription
} from "@/components/ui/dialog"
import { formatCurrency, formatDate } from "@/features/inventory/utils"
import { Calendar, User, FileText, Scale, Timer, ShieldCheck, CheckCircle2, DollarSign, Wallet, CreditCard, History, AlertCircle, Loader2 } from "lucide-react"
import type { Debt } from "../types"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { cn } from "@/lib/utils"
import { toast } from "sonner"
import { toastApiError } from "@/lib/api/toastApiError"
import { FORM_LABEL_CLASS, FORM_INPUT_CLASS } from "@/lib/data-table-layout"
import { useDebtPayments, useCashFundsList, useRecordDebtPayment } from "../hooks/useDebtPayments"
import { StatusBadge } from "@/components/shared/StatusBadge"
import { getDebtPaymentCopy } from "../lib/debtPaymentUi"

interface DebtDetailDialogProps {
  debt: Debt | null
  isOpen: boolean
  onClose: () => void
  /** Được gọi sau khi ghi trả nợ thành công để page refetch debt mới nhất. */
  onPaymentRecorded?: (debtId: number) => void
}

/** Format YYYY-MM-DD từ Date hôm nay */
function todayIso() {
  return new Date().toISOString().slice(0, 10)
}

function formatSuggestionLabel(amount: number): string {
  if (amount >= 1_000_000 && amount % 1_000_000 === 0) {
    return `${amount / 1_000_000} triệu`
  }
  return formatCurrency(amount)
}

/** Gợi ý các mức thanh toán một phần phổ biến (< công nợ còn lại). */
function buildSuggestedAmounts(remaining: number): number[] {
  if (remaining <= 0) return []
  const candidates = [500_000, 1_000_000, 2_000_000, 5_000_000, 10_000_000, 20_000_000]
  const valid = candidates.filter((v) => v < remaining)
  if (valid.length >= 2) {
    return valid.slice(-2)
  }
  if (valid.length === 1) {
    const half = Math.floor(remaining * 0.5)
    return half > 0 && half !== valid[0] && half < remaining ? [valid[0], half] : valid
  }
  const half = Math.floor(remaining * 0.5)
  return half > 0 && half < remaining ? [half] : []
}

export function DebtDetailDialog({ debt, isOpen, onClose, onPaymentRecorded }: DebtDetailDialogProps) {
  const [payAmount, setPayAmount] = useState("")
  const [payFundId, setPayFundId] = useState<string>("")
  const [payDate, setPayDate] = useState(todayIso())
  const [payNotes, setPayNotes] = useState("")
  const payAmountInputRef = useRef<HTMLInputElement>(null)

  const fundsQuery = useCashFundsList()
  const funds = fundsQuery.data?.items ?? []

  const paymentsQuery = useDebtPayments(debt?.id)
  const payments = paymentsQuery.data ?? []

  const recordMutation = useRecordDebtPayment(debt?.id ?? 0)

  // Phương án 3: Luôn để trống ô số tiền khi mở dialog để Staff chủ động nhập hoặc bấm gợi ý
  useEffect(() => {
    if (!isOpen) return
    setPayAmount("")
    setPayNotes("")
    setPayDate(todayIso())
    const defaultFund = funds.find((f) => f.isDefault && f.isActive) ?? funds.find((f) => f.isActive)
    setPayFundId(defaultFund ? String(defaultFund.id) : "")
  }, [isOpen, debt?.id]) // eslint-disable-line react-hooks/exhaustive-deps

  // Khi danh sách quỹ load xong mà chưa chọn quỹ → chọn quỹ mặc định
  useEffect(() => {
    if (payFundId !== "" || funds.length === 0) return
    const defaultFund = funds.find((f) => f.isDefault && f.isActive) ?? funds.find((f) => f.isActive)
    if (defaultFund) setPayFundId(String(defaultFund.id))
  }, [funds, payFundId])

  if (!debt) return null

  const remaining = debt.remainingAmount
  const paymentCopy = getDebtPaymentCopy(debt)
  const suggestedAmounts = buildSuggestedAmounts(remaining)
  const parsedAmount = parseFloat(payAmount)
  const isAmountValid = Number.isFinite(parsedAmount) && parsedAmount > 0 && parsedAmount <= remaining
  const amountError =
    payAmount !== "" && !Number.isFinite(parsedAmount) ? "Số tiền không hợp lệ"
      : Number.isFinite(parsedAmount) && parsedAmount <= 0 ? "Số tiền phải lớn hơn 0"
        : Number.isFinite(parsedAmount) && parsedAmount > remaining
          ? `Vượt quá công nợ hiện tại (${formatCurrency(remaining)}). Phần tiền thừa không được ghi nhận thanh toán công nợ.`
          : null

  const canSubmit = isAmountValid && !recordMutation.isPending && debt.status !== "Cleared"

  const handleRecord = async () => {
    if (!canSubmit) return
    const fundIdRaw = parseInt(payFundId, 10)
    const fundIdNum = Number.isFinite(fundIdRaw) && fundIdRaw > 0 ? fundIdRaw : null
    try {
      await recordMutation.mutateAsync({
        amount: parsedAmount,
        fundId: fundIdNum,
        paidOn: payDate || todayIso(),
        notes: payNotes.trim() || null,
      })
      toast.success(paymentCopy.successMessage)
      setPayAmount("")
      setPayNotes("")
      if (onPaymentRecorded) onPaymentRecorded(debt.id)
    } catch (e) {
      toastApiError(e, paymentCopy.errorMessage)
    }
  }

  return (
    <Dialog open={isOpen} onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="w-[95vw] sm:max-w-3xl lg:max-w-4xl p-0 overflow-hidden border-slate-200 shadow-xl rounded-2xl text-slate-900 max-h-[90vh] overflow-y-auto">
        <DialogHeader className="p-6 sm:p-8 sm:pb-6 pr-12 bg-slate-50/50 border-b border-slate-100">
          <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
            <div className="text-left min-w-0">
              <div className="flex flex-wrap items-center gap-3 mb-2">
                <StatusBadge status={
                  debt.status === "InDebt" ? "Active_debt"
                    : debt.status === "Partial" ? "Partial_debt"
                      : debt.status
                } />
                <span className="text-xs font-mono text-slate-400 whitespace-nowrap">Mã công nợ: {debt.debtCode}</span>
              </div>
              <DialogTitle className="text-2xl font-black tracking-tight text-slate-900 uppercase">
                CHI TIẾT CÔNG NỢ
              </DialogTitle>
              <DialogDescription className="sr-only">
                Chi tiết khoản công nợ {debt.debtCode} của {debt.partnerName}
              </DialogDescription>
            </div>

            <div className="flex items-center gap-4 bg-white px-5 py-3.5 rounded-xl border border-slate-200 shadow-sm shrink-0">
              <div className="h-10 w-10 rounded-xl flex items-center justify-center bg-slate-900 text-white shrink-0">
                <Scale size={20} />
              </div>
              <div className="text-right">
                <p className="text-[10px] text-slate-500 uppercase tracking-widest font-black">Nợ còn lại</p>
                <p className={cn(
                  "text-xl font-black tracking-tight whitespace-nowrap",
                  debt.status === "Cleared" ? "text-emerald-600" : "text-rose-600"
                )}>
                  {formatCurrency(remaining)}
                </p>
              </div>
            </div>
          </div>
        </DialogHeader>

        <div className="p-8 pt-6 space-y-8">
          {/* ── Ghi trả nợ (đặt lên đầu để thao tác thu/trả nợ ngay lập tức) ── */}
          {debt.status !== "Cleared" && (
            <div className="border border-slate-200 rounded-2xl overflow-hidden bg-white">
              <div className="flex flex-wrap items-center justify-between gap-3 px-6 py-4 bg-slate-50 border-b border-slate-100">
                <div className="flex items-center gap-3">
                  <div className="h-8 w-8 rounded-lg flex items-center justify-center bg-slate-900 text-white shrink-0">
                    <CreditCard size={16} />
                  </div>
                  <div>
                    <p className="text-[11px] font-black uppercase tracking-widest text-slate-500">
                      {debt.partnerType === "Customer" ? "Thanh toán công nợ" : "Thao tác"}
                    </p>
                    <p className="text-sm font-black text-slate-900">{paymentCopy.panelTitle}</p>
                  </div>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  {suggestedAmounts.map((amt) => (
                    <button
                      key={amt}
                      type="button"
                      onClick={() => setPayAmount(String(amt))}
                      className={cn(
                        "px-3 py-1.5 rounded-lg text-xs font-semibold border transition-colors",
                        parsedAmount === amt
                          ? "bg-slate-900 text-white border-slate-900"
                          : "bg-white text-slate-700 border-slate-200 hover:border-slate-400",
                      )}
                    >
                      {formatSuggestionLabel(amt)}
                    </button>
                  ))}
                  <button
                    type="button"
                    onClick={() => setPayAmount(String(remaining))}
                    className={cn(
                      "px-3 py-1.5 rounded-lg text-xs font-semibold border transition-colors",
                      parsedAmount === remaining
                        ? "bg-emerald-600 text-white border-emerald-600"
                        : "bg-emerald-50 text-emerald-700 border-emerald-200 hover:border-emerald-400",
                    )}
                  >
                    Thanh toán tất cả
                  </button>
                </div>
              </div>

              <div className="p-6 space-y-5">
                <div className="grid grid-cols-1 md:grid-cols-12 gap-5 items-start">
                  {/* Số tiền */}
                  <div className="md:col-span-4 space-y-2">
                    <Label className={cn(FORM_LABEL_CLASS, "flex items-center gap-1.5 whitespace-nowrap")}>
                      <DollarSign size={12} /> Số tiền thanh toán
                    </Label>
                    <Input
                      ref={payAmountInputRef}
                      type="number"
                      min={1}
                      max={remaining}
                      step="any"
                      value={payAmount}
                      onChange={(e) => setPayAmount(e.target.value)}
                      placeholder="Nhập số tiền khách trả..."
                      className={cn(FORM_INPUT_CLASS, "h-12 font-bold tabular-nums", amountError && "border-rose-400 focus:border-rose-500")}
                    />
                    {amountError && (
                      <p className="text-xs text-rose-600 flex items-start gap-1 mt-1">
                        <AlertCircle size={12} className="shrink-0 mt-0.5" /> <span>{amountError}</span>
                      </p>
                    )}
                  </div>

                  {/* Quỹ */}
                  <div className="md:col-span-5 space-y-2">
                    <Label className={cn(FORM_LABEL_CLASS, "flex items-center gap-1.5 whitespace-nowrap")}>
                      <Wallet size={12} /> Phương thức / Quỹ nhận
                    </Label>
                    <Select value={payFundId} onValueChange={setPayFundId}>
                      <SelectTrigger className={cn(FORM_INPUT_CLASS, "h-12 data-[size=default]:h-12 font-medium w-full [&>span]:truncate")}>
                        <SelectValue placeholder={fundsQuery.isPending ? "Đang tải..." : "Chọn quỹ (tùy chọn)"} />
                      </SelectTrigger>
                      <SelectContent className="rounded-xl border-slate-200 shadow-xl">
                        <SelectItem value="none">Không chọn quỹ</SelectItem>
                        {funds.filter((f) => f.isActive).map((f) => (
                          <SelectItem key={f.id} value={String(f.id)}>
                            {f.name} {f.isDefault ? "(Mặc định)" : ""}
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  </div>

                  {/* Ngày trả */}
                  <div className="md:col-span-3 space-y-2">
                    <Label className={cn(FORM_LABEL_CLASS, "flex items-center gap-1.5 whitespace-nowrap")}>
                      <Calendar size={12} /> Ngày trả
                    </Label>
                    <Input
                      type="date"
                      value={payDate}
                      onChange={(e) => setPayDate(e.target.value)}
                      className={cn(FORM_INPUT_CLASS, "h-12 font-medium")}
                    />
                  </div>
                </div>

                {/* Ghi chú thanh toán */}
                <div className="space-y-2">
                  <Label className={cn(FORM_LABEL_CLASS, "flex items-center gap-1.5 whitespace-nowrap")}>
                    <FileText size={12} /> Ghi chú giao dịch (tùy chọn)
                  </Label>
                  <Input
                    value={payNotes}
                    onChange={(e) => setPayNotes(e.target.value)}
                    placeholder="VD: Khách trả trước tiền mặt đợt 1..."
                    maxLength={250}
                    className={cn(FORM_INPUT_CLASS, "h-11")}
                  />
                </div>

                {/* Bảng đối chiếu realtime trước khi xác nhận */}
                <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-4 grid grid-cols-1 sm:grid-cols-3 gap-4 items-center">
                  <div>
                    <p className="text-[11px] font-bold uppercase tracking-wider text-slate-400">Công nợ hiện tại</p>
                    <p className="text-base font-black text-slate-900 tabular-nums">{formatCurrency(remaining)}</p>
                  </div>
                  <div>
                    <p className="text-[11px] font-bold uppercase tracking-wider text-slate-400">Số tiền thanh toán</p>
                    <p className="text-base font-black text-blue-600 tabular-nums">
                      {Number.isFinite(parsedAmount) && parsedAmount > 0 ? formatCurrency(parsedAmount) : "—"}
                    </p>
                  </div>
                  <div>
                    <p className="text-[11px] font-bold uppercase tracking-wider text-slate-400">Công nợ còn lại</p>
                    <div className="flex flex-wrap items-center gap-2">
                      <p className={cn(
                        "text-base font-black tabular-nums",
                        isAmountValid && remaining - parsedAmount === 0 ? "text-emerald-600" : "text-rose-600",
                      )}>
                        {isAmountValid ? formatCurrency(remaining - parsedAmount) : formatCurrency(remaining)}
                      </p>
                      {isAmountValid && (
                        <span className={cn(
                          "px-2 py-0.5 rounded-full text-[11px] font-bold",
                          remaining - parsedAmount === 0
                            ? "bg-emerald-100 text-emerald-700"
                            : "bg-amber-100 text-amber-800",
                        )}>
                          {remaining - parsedAmount === 0 ? "Tất toán toàn bộ" : "Thanh toán một phần"}
                        </span>
                      )}
                    </div>
                  </div>
                </div>
              </div>

              <div className="px-6 pb-6 flex items-center justify-between gap-4">
                <p className="text-xs text-slate-400">
                  Sau khi xác nhận, giao dịch sẽ khóa sổ và không cho sửa trực tiếp.
                </p>
                <div className="ml-auto shrink-0">
                  <Button
                    disabled={!canSubmit}
                    onClick={handleRecord}
                    className="h-11 px-8 font-black bg-slate-900 hover:bg-slate-800 text-white rounded-xl shadow-lg shadow-slate-200 uppercase tracking-widest text-xs"
                  >
                    {recordMutation.isPending ? (
                      <><Loader2 className="mr-2 h-4 w-4 animate-spin" /> Đang ghi...</>
                    ) : (
                      <><CreditCard className="mr-2" size={16} /> {paymentCopy.actionLabel}</>
                    )}
                  </Button>
                </div>
              </div>
            </div>
          )}

          {/* ── Thông tin khoản nợ ── */}
          <div className="grid grid-cols-2 gap-x-10 gap-y-6">
            {/* Row 1 */}
            <div className="space-y-2">
              <Label className="text-[10px] font-black uppercase tracking-widest text-slate-400 flex items-center gap-2 px-1">
                <User size={12} /> Đối tác
              </Label>
              <div className="h-14 bg-white border border-slate-100 rounded-2xl flex items-center px-5 font-bold text-slate-900 shadow-sm">
                {debt.partnerName}
              </div>
            </div>

            <div className="space-y-2">
              <Label className="text-[10px] font-black uppercase tracking-widest text-slate-400 flex items-center gap-2 px-1">
                <ShieldCheck size={12} /> Phân loại
              </Label>
              <div className="h-14 bg-white border border-slate-100 rounded-2xl flex items-center px-5 font-bold text-slate-900 shadow-sm uppercase text-xs tracking-wider">
                {debt.partnerType === 'Customer' ? 'Khách hàng' : 'Nhà cung cấp'}
              </div>
            </div>

            {/* Row 2 */}
            <div className="space-y-2">
              <Label className="text-[10px] font-black uppercase tracking-widest text-slate-400 flex items-center gap-2 px-1">
                <DollarSign size={12} /> Tổng giá trị khoản nợ
              </Label>
              <div className="h-14 bg-white border border-slate-100 rounded-2xl flex items-center px-5 font-black text-slate-900 shadow-sm text-lg">
                {formatCurrency(debt.totalAmount)}
              </div>
            </div>

            <div className="space-y-2">
              <Label className="text-[10px] font-black uppercase tracking-widest text-slate-400 flex items-center gap-2 px-1">
                <CheckCircle2 size={12} /> Đã thanh toán (tích lũy)
              </Label>
              <div className="h-14 bg-white border border-slate-100 rounded-2xl flex items-center px-5 font-black text-emerald-600 shadow-sm text-lg">
                {formatCurrency(debt.paidAmount)}
              </div>
            </div>

            {/* Row 3 */}
            <div className="space-y-2">
              <Label className="text-[10px] font-black uppercase tracking-widest text-slate-400 flex items-center gap-2 px-1">
                <Calendar size={12} /> Ngày ghi nhận
              </Label>
              <div className="h-14 bg-white border border-slate-100 rounded-2xl flex items-center px-5 font-bold text-slate-900 shadow-sm">
                {formatDate(debt.createdAt)}
              </div>
            </div>

            <div className="space-y-2">
              <Label className="text-[10px] font-black uppercase tracking-widest text-slate-400 flex items-center gap-2 px-1">
                <Timer size={12} /> Hạn thanh toán
              </Label>
              <div className="h-14 bg-white border border-slate-100 rounded-2xl flex items-center px-5 font-bold text-slate-900 shadow-sm italic">
                {debt.dueDate ? formatDate(debt.dueDate) : 'Không thiết lập'}
              </div>
            </div>

            {/* Row 4 - Full Description */}
            <div className="col-span-2 space-y-2">
              <Label className="text-[10px] font-black uppercase tracking-widest text-slate-400 flex items-center gap-2 px-1">
                <FileText size={12} /> Nội dung diễn giải chi tiết
              </Label>
              <div className="p-5 bg-slate-50/50 border border-slate-100 rounded-2xl font-medium text-slate-700 shadow-sm min-h-[100px] leading-relaxed italic">
                {debt.notes || "Không có diễn giải chi tiết cho khoản nợ này."}
              </div>
            </div>
          </div>

          {/* ── Lịch sử trả nợ ── */}
          <div className="border border-slate-200 rounded-2xl overflow-hidden">
            <div className="flex items-center gap-3 px-6 py-4 bg-slate-50 border-b border-slate-100">
              <div className="h-8 w-8 rounded-lg flex items-center justify-center bg-slate-900 text-white shrink-0">
                <History size={16} />
              </div>
              <div>
                <p className="text-[11px] font-black uppercase tracking-widest text-slate-500">Tra cứu</p>
                <p className="text-sm font-black text-slate-900">{paymentCopy.historyTitle}</p>
              </div>
              {paymentsQuery.isFetching && (
                <Loader2 size={14} className="ml-auto animate-spin text-slate-400" />
              )}
            </div>

            {paymentsQuery.isPending ? (
              <div className="p-8 text-center text-sm text-slate-400">Đang tải lịch sử...</div>
            ) : payments.length === 0 ? (
              <div className="p-8 text-center text-sm text-slate-400 italic">
                Chưa có lần trả nào được ghi nhận.
              </div>
            ) : (
              <div className="divide-y divide-slate-100">
                {[...payments].reverse().map((pmt, idx) => (
                  <div key={pmt.id ?? idx} className="flex items-center justify-between px-6 py-4 hover:bg-slate-50/50 transition-colors">
                    <div className="flex items-center gap-4">
                      <div className="h-9 w-9 rounded-xl bg-emerald-50 border border-emerald-100 flex items-center justify-center shrink-0">
                        <CheckCircle2 size={16} className="text-emerald-600" />
                      </div>
                      <div>
                        <p className="text-sm font-bold text-slate-900">{formatCurrency(pmt.amount)}</p>
                        <p className="text-xs text-slate-500 font-medium mt-0.5">
                          Mã CT: <span className="font-mono">{pmt.cashTransactionId}</span>
                          {pmt.notes ? <span className="ml-2 text-slate-600">· {pmt.notes}</span> : null}
                        </p>
                      </div>
                    </div>
                    <div className="text-right">
                      <p className="text-xs font-semibold text-slate-600">
                        {new Date(pmt.paidOn).toLocaleDateString("vi-VN")}
                      </p>
                      <p className="text-[10px] text-slate-400 mt-0.5">Ngày trả</p>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>

        <div className="p-8 bg-slate-50 border-t border-slate-100 flex justify-end gap-3">
          <Button variant="ghost" onClick={onClose} className="px-6 font-bold text-slate-400 hover:text-slate-900 rounded-xl">Đóng</Button>
          <Button className="bg-slate-900 hover:bg-slate-800 text-white px-8 font-black uppercase tracking-widest shadow-lg shadow-slate-200 rounded-xl">
            <Wallet className="mr-2" size={18} /> In sao kê nợ
          </Button>
        </div>
      </DialogContent>
    </Dialog>
  )
}
