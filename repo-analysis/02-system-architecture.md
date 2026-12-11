# 02. System Architecture & Component Interaction

## 1. Architectural Style & Design Principles

The system adopts a **Three-Tier Modular Microservice Architecture** augmented with an asynchronous **AI Agent Gateway** and **LLM Tool Execution Loop**:

1. **Presentation Layer (Frontend SPA):**
   * Built as a modern Single Page Application (SPA) using React 19, Vite 8, and TailwindCSS v4.
   * Interacts with the backend via RESTful JSON APIs and Server-Sent Events (SSE) for streaming AI conversational responses.
   * State management divided into server-cache (`@tanstack/react-query`) and local workflow stores (`zustand` for POS retail cart, `sessionStorage` for chat persistence).

2. **Core ERP & Gateway Layer (Spring Boot 3):**
   * Serves as the system of record (SoR) and the primary API Gateway.
   * Implements layered design: `Controller -> Service -> Repository -> Database Entity`.
   * Enforces role-based access control (RBAC) and JWT authentication.
   * Provides the Server-Sent Events (SSE) typewriter bridge between client browsers and the AI Service.
   * Exposes a secured **Internal Business API** (`/internal/api/v1/business/**`) that translates AI tool requests into transactional database queries.

3. **Intelligence Layer (Python FastAPI AI Service):**
   * Implements an Autonomous ReAct (Reasoning + Acting) Agent.
   * Components:
     * **Hybrid Intent Router:** Regex-driven fast-path routing for common retail queries (reducing latency to <500ms).
     * **Agent Orchestrator:** Manages conversation turn loop, tool calling execution, and hallucination guardrails.
     * **Tool Registry:** Standardized catalog of 10 business tools with JSON schemas compatible with OpenAI / Gemini function calling declarations.
     * **LLM Provider Adapters:** Pluggable adapter pattern supporting Ollama (local private models), Google Gemini, and OpenAI.
     * **Response Validator & Normalizer:** Ensures currency formatting, removes hallucinated markdown links, and strips raw SQL error traces.

4. **Persistence Layer (PostgreSQL 15):**
   * Relational database storing catalog, stock receipts, multi-unit conversions, sales orders, ledger entries, contractor debts, and full AI conversation audit logs.

---

## 2. Component Diagram

```
+-----------------------------------------------------------------------------------+
|                                 CLIENT BROWSER                                    |
|   +---------------------------------------------------------------------------+   |
|   |  React 19 SPA (Zustand Cart, TanStack Query Cache, Web Speech API vi-VN)   |   |
|   +---------------------------------------------------------------------------+   |
+--------------------------+---------------------------------+----------------------+
                           | REST API (JWT)                  | SSE Stream
                           v                                 v
+-----------------------------------------------------------------------------------+
|                           SPRING BOOT 3 BACKEND (Port 8080)                       |
|   +------------------------+   +-----------------------+   +-------------------+  |
|   |  Security / Auth / JWT |   | Core ERP Controllers  |   | StoreChatGateway  |  |
|   |  (Stateless HS256)     |   | (POS, Catalog, Stock) |   | (SSE Typewriter)  |  |
|   +------------------------+   +-----------------------+   +---------+---------+  |
|                                                                      |            |
|   +--------------------------------------------------------------+   | HTTP POST  |
|   | Internal Business API Controller (/internal/api/v1/business) |   | (X-Token)  |
|   +------------------------------+-------------------------------+   |            |
+----------------------------------|-----------------------------------|------------+
                                   ^                                   |
                Tool Execution     |                                   v
             (REST JSON / Internal)|   +--------------------------------------------+
                                   +---|       FASTAPI AI SERVICE (Port 8000)       |
                                       |  +---------------------------------------+ |
                                       |  |  Agent Orchestrator (ReAct Turn Loop) | |
                                       |  +-------------------+-------------------+ |
                                       |                      |                     |
                                       |  +-------------------+-------------------+ |
                                       |  | Hybrid Intent Router / Tool Registry  | |
                                       |  +-------------------+-------------------+ |
                                       |                      |                     |
                                       |  +-------------------+-------------------+ |
                                       |  | Multi-Provider Adapter (Ollama/Gemini)| |
                                       |  +-------------------+-------------------+ |
                                       +----------------------|---------------------+
                                                              v
+-------------------------------+             +-------------------------------------+
|      POSTGRESQL 15 DATABASE   |             |        LLM INFERENCE ENGINE         |
|  - Relational ERP Entities    |             |  - Local Ollama (qwen2.5 / llama3)  |
|  - Multi-unit Conversions     |             |  - Cloud Google Gemini 1.5 Flash    |
|  - Audit Sessions & Debts     |             |  - Cloud OpenAI gpt-4o-mini         |
+-------------------------------+             +-------------------------------------+
```

---

## 3. Communication Protocols & Boundaries

| Boundary | Protocol | Format | Security / Auth | Responsibility |
| :--- | :--- | :--- | :--- | :--- |
| **Frontend <-> Backend (ERP)** | HTTP / REST | JSON | `Authorization: Bearer <JWT>` | Standard CRUD, user logins, POS checkout, inventory operations. |
| **Frontend <-> Backend (Chat)** | HTTP / SSE | `text/event-stream` | None / Session Cookie / Token | Real-time token streaming (`event: delta`), progress indicators (`event: progress`), finalization (`event: done`). |
| **Backend <-> AI Service** | HTTP / REST | JSON | `X-Internal-Token: <token>`, `X-Store-Id: <id>` | Relaying chat prompts from Gateway to AI Orchestrator. |
| **AI Service <-> Backend (Tools)** | HTTP / REST | JSON | `X-Internal-Token: <token>`, `X-Store-Id: <id>` | Executing business tools against live database records. |
| **AI Service <-> LLM Engine** | HTTP / REST | JSON (OpenAI / Gemini SDK) | Bearer Token / API Key | Generating reasoning traces and function calling parameters. |
| **Backend <-> PostgreSQL** | TCP / JDBC | Binary SQL | Database credentials (`postgres`/`postgrespassword`) | Data persistence, ACID transactions, relational joins. |
| **Backend <-> Telegram API** | HTTPS / REST | Form URL Encoded | Bot Token & Chat ID | Async webhook notifications for critical events (order cancellation). |

---

## 4. Authentication & Authorization Architecture

### A. End-User Authentication (RBAC)
* **Token Format:** JSON Web Token (JWT) signed with HS256 algorithm ([`JwtTokenProvider.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/security/JwtTokenProvider.java)).
* **Filter:** `JwtAuthenticationFilter` intercepts requests before `UsernamePasswordAuthenticationFilter`.
* **State:** Fully stateless (`SessionCreationPolicy.STATELESS`).
* **Roles:**
  * `ROLE_STORE_OWNER`: Full administrative access (pricing, finance, staff management, executive dashboards).
  * `ROLE_SALES_STAFF`: Restricted access (POS retail checkout, product lookup, order creation, order cancellation).
* **Exception Handlers:**
  * Unauthenticated requests return HTTP 401 with structured JSON `{ success: false, error: "UNAUTHORIZED", message: "..." }`.
  * Forbidden actions return HTTP 403 with structured JSON `{ success: false, error: "FORBIDDEN", message: "..." }`.

### B. Machine-to-Machine (Internal Microservice) Security
* Calls between `StoreChatGatewayController` (Backend) and `ai-service` use a shared secret token:
  * Header: `X-Internal-Token: retail-internal-secret-token-v1`
  * Header: `X-Store-Id: <store_id>`
* Verified by:
  * Backend: `InternalBusinessApiController.validateAuthAndStore()`
  * AI Service: `app.security.internal_auth.verify_internal_token()`
* This ensures that neither arbitrary external clients nor prompt injection exploits can execute internal business tools without proper store partitioning.

---

## 5. Background Processing & Concurrency

1. **Asynchronous SSE Streaming Thread:**
   * Handled by Spring's `ResponseBodyEmitter` in a dedicated worker thread spawned per chat connection.
   * Chunked Typewriter delay (15-25ms per chunk) ensures smooth frontend rendering without layout thrashing.
2. **AI Tool Loop Concurrency:**
   * Fast-path intent routing runs asynchronously in Python's `asyncio` event loop.
   * HTTP tool calls to the backend use `httpx.AsyncClient` with strict connection timeouts (10 seconds per tool).
3. **Database Concurrency & Locking:**
   * PostgreSQL row-level locks on stock reduction and order transactions.
   * `persistTurnBestEffort()` runs asynchronously without blocking user response.

