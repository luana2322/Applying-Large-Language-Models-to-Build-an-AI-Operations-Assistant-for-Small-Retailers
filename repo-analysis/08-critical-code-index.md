# 08. Critical Code References & Implementation Index

This index highlights the core files across the repository that an external AI analyst (Claude) should inspect first to understand system behavior and domain logic.

---

## 1. Backend Core Files (Java 21 / Spring Boot 3)

### 1. [`backend/src/main/java/com/retail/assistant/security/SecurityConfig.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/security/SecurityConfig.java)
* **Responsibility:** Configures stateless Spring Security filter chain, BCrypt password hashing, authentication entry points, and path permissions.
* **Key Components:** `filterChain()`, `passwordEncoder()`, `corsConfigurationSource()`.
* **Why it matters:** Controls which routes require user JWT versus internal microservice tokens.

### 2. [`backend/src/main/java/com/retail/assistant/controller/system/StoreChatGatewayController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/system/StoreChatGatewayController.java)
* **Responsibility:** Serves as the real-time bridge between the frontend and the AI service. Emits Server-Sent Events (`event: progress`, `event: delta`, `event: done`) and streams responses using a typewriter pacing algorithm.
* **Key Components:** `streamChatWithAi()`, `persistTurnBestEffort()`.
* **Why it matters:** Core entry point for all conversational AI interactions and turn persistence.

### 3. [`backend/src/main/java/com/retail/assistant/controller/internal/InternalBusinessApiController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/internal/InternalBusinessApiController.java)
* **Responsibility:** Implements the 10 secured business tools executed by the AI service. Translates JSON tool requests into direct transactional database queries.
* **Key Components:** `validateAuthAndStore()`, `@PostMapping("/sales-summary")`, `@PostMapping("/sanitary-combo")`, `@PostMapping("/search-products")`.
* **Why it matters:** Defines the boundary of what data and actions the AI agent can query and perform.

### 4. [`backend/src/main/java/com/retail/assistant/controller/system/RetailCheckoutCompatController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/system/RetailCheckoutCompatController.java)
* **Responsibility:** Executes atomic retail checkout at the POS terminal: validates stock balance, creates sale order, deducts inventory, writes inventory logs, and logs cash drawer revenue.
* **Key Components:** `checkout()`.
* **Why it matters:** Handles primary revenue generation and warehouse stock depletion transactions.

### 5. [`backend/src/main/java/com/retail/assistant/controller/system/GeneralCompatController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/system/GeneralCompatController.java)
* **Responsibility:** Order cancellations, operator resolution, stock restoration, and asynchronous Telegram alert webhooks.
* **Key Components:** `cancelOrder()`, `sendTelegramAlert()`.
* **Why it matters:** Critical for operational auditing and stock recovery integrity.

---

## 2. AI Service Core Files (Python 3.11 / FastAPI)

### 1. [`ai-service/app/agent/orchestrator.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/agent/orchestrator.py)
* **Responsibility:** Coordinates the multi-turn ReAct reasoning loop, handles fast-path routing, calls tools via `BusinessApiClient`, compacts tool results, and applies safety recursion limits.
* **Key Components:** `AgentOrchestrator.run()`, `_compact_tool_payload()`, `_cap_result()`.
* **Why it matters:** The central nervous system of the AI Agent.

### 2. [`ai-service/app/agent/hybrid_router.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/agent/hybrid_router.py)
* **Responsibility:** Deterministic regex intent router that bypasses turn-1 LLM thinking for common inquiries (revenue, profit, restock, electrical search, sanitary combos).
* **Key Components:** `HybridIntentRouter.route()`.
* **Why it matters:** Drastically reduces p95 latency and token usage.

### 3. [`ai-service/app/llm/provider_adapter.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/llm/provider_adapter.py)
* **Responsibility:** Unified multi-provider abstraction for Ollama (OpenAI-compatible), Google Gemini, and OpenAI.
* **Key Components:** `BaseLLMAdapter`, `OllamaLLMAdapter`, `GeminiLLMAdapter`, `OpenAILLMAdapter`.
* **Why it matters:** Enables seamless switching between local and cloud LLM providers without code changes.

### 4. [`ai-service/app/tools/registry.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/tools/registry.py)
* **Responsibility:** Thread-safe registry holding schemas for all 10 business tools, converting them into OpenAI/Gemini function calling declarations.
* **Key Components:** `ToolRegistry.register()`, `to_gemini_declarations()`.
* **Why it matters:** Enforces function calling schema contracts.

---

## 3. Frontend Core Files (React 19 / TypeScript)

### 1. [`frontend/src/features/ai/pages/ChatBotPage.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/ai/pages/ChatBotPage.tsx)
* **Responsibility:** AI conversational user interface. Features native Vietnamese Web Speech API (`vi-VN`) voice input, auto-focus, session persistence via `sessionStorage`, and real-time SSE streaming.
* **Key Components:** `ChatBotPage()`, `startVoiceInput()`, `startAssistantStream()`.
* **Why it matters:** Primary touchpoint for natural language operations.

### 2. [`frontend/src/features/ai/components/AiChatComboActionCard.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/ai/components/AiChatComboActionCard.tsx)
* **Responsibility:** Parses AI assistant text for recommended products/combos, calculates 5% package discount, and provides a 1-click button to push items into POS cart.
* **Key Components:** `extractComboItems()`, `handleImportToPos()`.
* **Why it matters:** Bridges the gap between conversational advice and transactional sales.

### 3. [`frontend/src/features/orders/store/useOrderStore.ts`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/orders/store/useOrderStore.ts)
* **Responsibility:** Global Zustand store managing the active POS shopping cart, customer selection, discounts, unit modifications, and total calculations.
* **Key Components:** `addItem()`, `updateItemUnit()`, `setDiscount()`, `getFinalTotal()`.
* **Why it matters:** Core state container for point-of-sale transactions.

