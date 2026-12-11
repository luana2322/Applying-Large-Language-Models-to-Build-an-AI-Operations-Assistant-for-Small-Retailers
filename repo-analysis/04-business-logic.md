# 04. Business Logic Analysis & Workflow Tracing

This document provides complete end-to-end technical traces of the mission-critical business workflows implemented in the codebase, detailing input, data transformation, validation, cross-file execution flow, and persistence.

---

## Workflow 1: AI Operations Chat & ReAct Tool Execution Loop

### 1. Business Purpose
Allows retail store owners and employees to ask natural language questions in Vietnamese (e.g. revenue, profits, low stock, restocking suggestions, contractor debts, sanitary combos) and receive deterministic, verifiable business responses grounded in real-time ERP data.

### 2. Cross-File Execution Flow
1. **Frontend Initiation:**
   * File: [`ChatBotPage.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/ai/pages/ChatBotPage.tsx) -> `handleSend()`
   * Transmits query via [`aiChatSse.ts`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/ai/api/aiChatSse.ts) (`startAiChatPostStream()`) using HTTP POST with `Accept: text/event-stream`.
2. **Spring Boot Gateway:**
   * File: [`StoreChatGatewayController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/system/StoreChatGatewayController.java) -> `streamChatWithAi()`
   * Resolves store identity from header `X-Store-Code`, constructs HTTP request with secret header `X-Internal-Token`, sends initial SSE event `event: progress`, and calls `POST http://ai-service:8000/internal/v1/ai/chat`.
3. **AI Service Reception & Hybrid Routing:**
   * File: [`app/api/chat.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/api/chat.py) -> `chat_endpoint()` verifies `verify_internal_token()`.
   * File: [`app/agent/orchestrator.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/agent/orchestrator.py) -> `AgentOrchestrator.run()`
   * File: [`app/agent/hybrid_router.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/agent/hybrid_router.py) -> `intent_router.route()` checks regex patterns for high-frequency intents. If matched on Turn 1, skips preliminary LLM reasoning and immediately executes the target tool.
4. **Tool Execution Loop (ReAct Acting Phase):**
   * File: [`app/clients/business_api_client.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/clients/business_api_client.py) -> `BusinessApiClient.call_tool()`
   * Sends HTTP POST to Spring Boot Backend at `/internal/api/v1/business/{endpoint}`.
   * File: [`InternalBusinessApiController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/internal/InternalBusinessApiController.java) executes JPA / JdbcTemplate queries with store isolation (`store_id = ?`) and returns `ToolResponse<T>`.
5. **Answer Synthesis & Recursion Breaker:**
   * Tool result is compacted via `_compact_tool_payload()` to prevent context bloat.
   * Next LLM call receives tool results with `tool_declarations = []` to force the model to synthesize text instead of looping.
6. **Response Validation & Gateway Streaming:**
   * File: [`app/agent/response_validator.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/agent/response_validator.py) masks internal system errors and formats currency.
   * Gateway chunks the final text into 15-25ms slices and emits `event: delta` over SSE.
   * Gateway saves full turn in PostgreSQL `ai_conversations` and `ai_messages` tables via `persistTurnBestEffort()`.

---

## Workflow 2: Sanitary & Bathroom Combo Advisory + POS Import

### 1. Business Purpose
A homeowner or contractor asks for recommendations on fixtures for a bathroom (e.g. *"nhà vệ sinh 15 m2 thì nên mua gì"*). The AI advises a coordinated set of fixtures, matching tiles, and required plumbing accessories with a 5% combo discount, allowing the cashier to load all recommended products into the POS checkout cart with 1 click.

### 2. Execution Flow
1. **User Voice / Text Input:**
   * User either types or clicks Mic (Web Speech API `vi-VN`) in [`ChatBotPage.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/ai/pages/ChatBotPage.tsx).
2. **Intent Matching:**
   * `hybrid_router.py` detects keywords (`"nhà vệ sinh"`, `"phòng tắm"`, `"lavabo"`, `"combo"`).
   * Fast-routes to tool `recommend_sanitary_combo` with `{ color: "Trắng tuyết", installation_type: "Đặt bàn" }`.
3. **Internal Business API Execution:**
   * [`InternalBusinessApiController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/internal/InternalBusinessApiController.java) -> `@PostMapping("/sanitary-combo")`
   * Builds coordinated combo:
     * Chậu Lavabo sứ đặt bàn Nano (`TBVS-LVB-01`: 1.650.000đ)
     * Vòi Lavabo nóng lạnh thân cao Đen mờ (`TBVS-VOI-01`: 720.000đ)
     * Bộ xả xi-phông thoát nước nhấn nắp sứ (`TBVS-XP-01`: 190.000đ)
     * Cặp van góc Inox 304 kèm dây cấp (`TBVS-VG-01`: 150.000đ)
     * Keo Silicone trung tính Apolo A500 (`DN-KEO-APOLO`: 60.000đ)
     * Gạch Calacatta White (`GM-CALA-60`) & Gạch Terrazzo (`GM-TERRA-01`)
   * Calculates 5% package discount and returns `SanitaryComboData`.
4. **Action Card Rendering:**
   * In [`ChatBotPage.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/ai/pages/ChatBotPage.tsx), [`AiChatComboActionCard.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/ai/components/AiChatComboActionCard.tsx) extracts matching SKUs and displays a dedicated action card listing all items, unit prices, and final discounted price.
5. **One-Click POS Import:**
   * Cashier clicks `[ 🛒 Nhập vào đơn Bán lẻ (POS) → ]`.
   * Function calls `useOrderStore.getState().addItem()` for each item, sets 5% combo discount, and calls `navigate("/orders/retail")`.
   * Cashier arrives at POS screen with cart pre-populated for immediate payment.

---

## Workflow 3: POS Retail Checkout & Multi-Unit Inventory Deduction

### 1. Business Purpose
High-velocity cashier checkout for retail walk-in customers and plumbers. Supports barcode scanning, selling in alternate packaging units (e.g. buying 15 meters of pipe instead of whole 4m pipe, or buying 1 roll of wire instead of single meters), payment recording, and immediate stock depletion.

### 2. Execution Flow
1. **Product Selection & Unit Resolution:**
   * File: [`POSProductSelector.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/orders/components/POSProductSelector.tsx)
   * Fetches product rows from `GET /api/v1/pos/products`.
   * File: [`PosProductCompatController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/catalog/PosProductCompatController.java) reads base unit and joins `product_unit_conversions` to calculate alternate prices based on `conversion_rate`.
2. **Cart Management:**
   * File: [`useOrderStore.ts`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/orders/store/useOrderStore.ts)
   * Updates quantities, applies order discounts, and computes `getFinalTotal()`.
3. **Checkout Submission:**
   * File: [`POSCartPanel.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/orders/components/POSCartPanel.tsx) -> `handleCheckout()`
   * Calls `POST /api/v1/retail/checkout` with customer ID, line items (product ID, unit ID, quantity, price), payment method (Cash / Transfer), and notes.
4. **Backend Transaction Execution:**
   * File: [`RetailCheckoutCompatController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/system/RetailCheckoutCompatController.java) -> `checkout()`
   * Validates available stock in `inventory` table.
   * Inserts into `sale_orders` (status: `Completed`, payment_status: `Paid`, order_code: `ORD-YYYYMMDD-XXXX`).
   * Inserts records into `order_detail` for each line.
   * Inserts into `order_payments` with payment method.
   * Deducts quantity from `inventory` table (converted to base unit).
   * Inserts audit records into `inventory_log` (change_type: `SALE`).
   * Updates cash fund in `cash_funds` if paid by cash.
5. **Print & Notification:**
   * Returns generated `order_id` and invoice details for immediate receipt printing.

---

## Workflow 4: Order Cancellation with Stock Recovery & Telegram Audit

### 1. Business Purpose
When a customer returns items or an order is entered mistakenly, staff or owner can cancel the order. Stock is automatically restored to the warehouse, cash fund is adjusted, and an alert is dispatched to the store owner's Telegram channel.

### 2. Execution Flow
1. **User Action:**
   * User opens order details in [`OrderDetailDialog.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/orders/components/OrderDetailDialog.tsx), inputs cancellation reason (e.g. "Khách đổi ý"), and confirms cancellation.
   * Calls `POST /api/v1/orders/{id}/cancel` via [`salesOrdersApi.ts`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/orders/api/salesOrdersApi.ts).
2. **Backend Security & Authorization:**
   * File: [`GeneralCompatController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/system/GeneralCompatController.java) -> `cancelOrder()`
   * Resolves authenticated operator from JWT (`User.id`, `User.fullName`, `Role.name`).
3. **Database Updates:**
   * Verifies order is not already cancelled.
   * Sets `sale_orders.status = 'Cancelled'`.
   * Sets `cancel_reason = ?`, `cancelled_at = NOW()`, `cancelled_by = operatorId`.
   * Loops through `order_detail` lines: restores quantities back into `inventory` and writes `inventory_log` entries with type `RETURN`.
   * Inserts record into `audit_logs` tracking the cancellation.
4. **External Alerting:**
   * Asynchronously calls `sendTelegramAlert()` to dispatch formatted Markdown alert:
     `🚨 [HỦY ĐƠN HÀNG] Đơn #ORD-XXXX | Người hủy: Trần Văn Minh (Nhân viên) | Lý do: Khách đổi ý | Tổng tiền: 720.000 đ`.

---

## Workflow 5: Contractor Debt & Credit Account Management

### 1. Business Purpose
Electrical and plumbing stores frequently supply materials to independent contractors and construction sites on credit (bán nợ công trình). This workflow tracks outstanding receivables, aging days, overdue alerts, and partial debt collections.

### 2. Execution Flow
1. **Debt Query (AI or Admin Screen):**
   * Controller: [`ContractorDebtController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/debt/ContractorDebtController.java)
   * Queries `partner_debts` joined with `customers` and `customer_projects`.
   * Calculates `days_overdue` (`CURRENT_DATE - due_date`).
   * Categorizes risk into `NORMAL`, `WARNING` (>30 days), or `HIGH_RISK` (>60 days).
2. **Debt Repayment Recording:**
   * Plumber pays partial balance.
   * Endpoint `POST /api/v1/contractor-debts/{id}/pay` records payment in `debt_payments`.
   * Decrements `remaining_amount` in `partner_debts`.
   * If `remaining_amount == 0`, sets `status = 'SETTLED'`.
   * Automatically creates an incoming ledger entry in `finance_ledger` (type `INCOME`).

