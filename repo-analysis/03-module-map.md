# 03. Comprehensive Module Map & Responsibility Matrix

## 1. Backend Module Map (`com.retail.assistant`)

| Subsystem / Package | Key Classes & Controllers | Responsibilities | Key Dependencies |
| :--- | :--- | :--- | :--- |
| **Security & Auth** | `SecurityConfig`, `JwtAuthenticationFilter`, `JwtTokenProvider`, `AuthController` | JWT token generation, password encryption (BCrypt), stateless request filtering, login/logout, password change. | JJWT, Spring Security, User & Role Repositories |
| **AI Gateway** | `StoreChatGatewayController`, `AiConversationInternalController` | Relays client chat prompts to `ai-service`, parses JSON/SSE, handles typewriter token streaming, records conversation audit log. | `RestTemplate`, `AiConversationService`, `StoreRepository` |
| **Internal Business API** | `InternalBusinessApiController` | 10 secured endpoints (`/sales-summary`, `/profit-summary`, `/top-products`, `/inventory-status`, `/slow-moving-products`, `/expense-summary`, `/restock-suggestions`, `/search-products`, `/contractor-debts`, `/sanitary-combo`). | Core Domain Services (`SalesService`, `InventoryService`, `ProfitService`), `JdbcTemplate` |
| **Catalog & Products** | `ProductController`, `ProductCompatController`, `PosProductCompatController`, `CategoryController`, `ProductUnitController` | CRUD for electrical & sanitary items, hierarchical categories, multi-unit sales conversions (e.g. cuộn 100m -> mét lẻ, cây 4m -> mét). | `ProductRepository`, `CategoryRepository`, `JdbcTemplate` |
| **Point-of-Sale & Sales** | `RetailCheckoutCompatController`, `OrderController`, `SaleOrderController`, `CustomerController`, `VoucherController` | High-speed POS retail checkout, barcode lookups, invoice generation, discount & voucher redemption, customer profile management. | `SaleOrderRepository`, `InventoryService`, `CashFundRepository` |
| **Inventory & Warehousing** | `InventoryController`, `InventoryLogController`, `StockDispatchController`, `StockReceiptController`, `ReorderPlannerCompatController` | Real-time warehouse balance, multi-bin location management, stock-in receipts from suppliers, stock dispatch, physical audit sessions. | `InventoryRepository`, `StockReceiptRepository`, `ProductRepository` |
| **Finance & Cashflow** | `CashFundController`, `CashTransactionController`, `FinanceLedgerController`, `ContractorDebtController` | Cash drawer management, daily shift closings, operational expense logging (điện, nước, mặt bằng), contractor debt accounts & repayment receipts. | `CashFundRepository`, `FinanceLedgerRepository`, `JdbcTemplate` |
| **System Operations** | `GeneralCompatController`, `FullOperationsCompatController`, `DashboardRichController`, `RoleController` | Order cancellations with stock recovery, Telegram alerts, real-time KPI dashboards, user management, table display settings. | `SaleOrderRepository`, `AuditLogRepository`, External Telegram API |

---

## 2. AI Service Module Map (`ai-service/app`)

| Module / Package | Key Files | Responsibility |
| :--- | :--- | :--- |
| **HTTP API Layer** | `api/chat.py`, `api/health.py`, `main.py` | FastAPI endpoint routers, lifespan management, internal authentication dependency injection. |
| **Agent Orchestrator** | `agent/orchestrator.py` | Core ReAct loop, fingerprint deduplication, recursion guardrails (`max_turns=3`, `max_tools=5`), LLM call coordination. |
| **Hybrid Intent Router** | `agent/hybrid_router.py` | Pattern-based instant routing for deterministic retail queries (sales, profit, restock, electrical search, sanitary combos). |
| **Context Management** | `agent/context_manager.py` | Ephemeral conversation turn memory, session metadata, last intent tracking for context-aware multi-turn dialogues. |
| **Prompt Engineering** | `agent/prompt_builder.py`, `prompts/retail_assistant_v1.txt` | Grounded system instructions, Vietnamese retail terminology, tone control, formatting constraints, security rules. |
| **Response Validation** | `agent/response_validator.py` | Hallucination cleaner, currency sanitizer (`VND`), SQL exception masking, tool output summarization. |
| **Tool Registry & Execution** | `tools/registry.py`, `tools/dien_nuoc_tools.py`, `tools/restock_tools.py`, `tools/sales_tools.py`, `tools/profit_tools.py`, `tools/inventory_tools.py`, `tools/sanitary_recommend_tools.py` | Schema definitions matching Gemini/OpenAI tool call specifications, parameter typing, and registration hooks. |
| **LLM Provider Adapters** | `llm/client.py`, `llm/provider_adapter.py` | Pluggable interface (`BaseLLMAdapter`) implementations: `OllamaLLMAdapter`, `GeminiLLMAdapter`, `OpenAILLMAdapter`, `MockLLMAdapter`. |
| **Business API Client** | `clients/business_api_client.py` | Asynchronous HTTP client wrapping Spring Boot internal endpoints with timeout handling and error mapping. |
| **Evaluation Framework** | `evaluation/runner.py`, `evaluation/dataset.py`, `evaluation/metrics.py` | Benchmark runner assessing tool selection accuracy, argument precision, hallucination rate, and p95 latency. |

---

## 3. Frontend Module Map (`frontend/src/features`)

| Feature Directory | Key Components & Hooks | Business Capability |
| :--- | :--- | :--- |
| `features/ai` | `ChatBotPage.tsx`, `AiChatMessageText.tsx`, `AiChatComboActionCard.tsx`, `api/aiChatSse.ts`, `hooks/useTextToSpeech.ts` | AI Chat interface, SSE streaming client, real-time Vietnamese Web Speech API voice input, session persistence, combo POS import card. |
| `features/orders` | `RetailPage.tsx`, `POSProductSelector.tsx`, `POSCartPanel.tsx`, `OrderTable.tsx`, `OrderDetailDialog.tsx`, `store/useOrderStore.ts` | Fast POS retail checkout screen, barcode scanner input, multi-unit price selection, order history, order cancellation modal. |
| `features/inventory` | `InventoryPage.tsx`, `StockReceiptPage.tsx`, `StockDispatchPage.tsx`, `AuditSessionPage.tsx` | Stock inventory table, supplier receiving receipts, inter-branch dispatches, inventory audit discrepancy reconciliation. |
| `features/product-management`| `ProductsPage.tsx`, `CategoriesPage.tsx`, `CustomerTable.tsx`, `ProductFormDialog.tsx` | Product catalog CRUD, multi-unit conversions (cuộn/cây/mét), supplier associations, customer credit directory. |
| `features/cashflow` | `CashflowPage.tsx`, `CashFundCard.tsx`, `LedgerTable.tsx`, `ContractorDebtPage.tsx` | Daily cash drawer management, income/expense vouchers, construction contractor debt tracking, payment logging. |
| `features/dashboard` | `DashboardPage.tsx`, `KPISummaryCards.tsx`, `RevenueBarChart.tsx`, `TopProductsTable.tsx` | Executive KPI view (revenue, profit, stock alerts, overdue receivables) with period filters (today, 7 days, 30 days). |
| `features/settings` | `EmployeesPage.tsx`, `EmployeeTable.tsx`, `StoreProfilePage.tsx` | Staff account management, role assignment (Owner vs Staff), store contact & receipt footer configuration. |
| `features/auth` | `LoginPage.tsx`, `ChangePasswordDialog.tsx`, `store/useAuthStore.ts` | User login, JWT storage in `sessionStorage`, change password dialog. |

---

## 4. Module Interaction Matrix

```
                      +-------------------------------------------------------+
                      |                      FRONTEND                         |
                      |  [POS/Orders]  [Inventory]  [Finance]  [AI Chat Page] |
                      +-------+-------------+----------+--------------+-------+
                              |             |          |              |
                      REST    |      REST   |   REST   |      SSE     |
                      (JWT)   |      (JWT)  |   (JWT)  |    (Stream)  |
                              v             v          v              v
+-----------------------------------------------------------------------------+
|                           SPRING BOOT BACKEND                               |
|   +----------------------------------------------------------------------+  |
|   | Controller Layer (Sales, Inventory, Finance, Catalog, Settings)       |  |
|   +-----------------------------------+----------------------------------+  |
|                                       |                                     |
|   +-----------------------------------+----------------------------------+  |
|   | Domain Service Layer (ACID Transactions, Stock Updates, Ledgers)     |  |
|   +-----------------------------------+----------------------------------+  |
|                                       |                                     |
|   +-----------------------------------+----------------------------------+  |
|   | Gateway & Internal API (StoreChatGateway, InternalBusinessApi)       |  |
|   +-----------------------------------+----------------------------------+  |
+---------------------------------------|-------------------------------------+
                                        | HTTP REST (X-Internal-Token)
                                        v
+-----------------------------------------------------------------------------+
|                           FASTAPI AI SERVICE                                |
|   +----------------------------------------------------------------------+  |
|   | Orchestrator -> Hybrid Router -> Tool Registry -> LLM Provider       |  |
|   +----------------------------------------------------------------------+  |
+-----------------------------------------------------------------------------+
```

