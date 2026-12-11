# Repository Knowledge Package for External AI (Claude) Analysis

## 1. Project Summary

* **Project Title:** Applying Large Language Models to Build an AI Operations Assistant for Small Retailers (Mini ERP & AI Assistant).
* **Domain:** Smart Retail Management for Hardware, Electrical, Plumbing, and Sanitary Fixtures stores (Cửa hàng Vật tư Điện Nước & Thiết Bị Vệ Sinh SmartRetail).
* **Architecture:** Three-tier microservice architecture:
  * **Frontend:** React 19 Single Page Application with TanStack Query, Zustand, and native Web Speech API (`vi-VN`).
  * **Backend Gateway & Core ERP:** Spring Boot 3.3.4 (Java 21) handling REST APIs, JWT authentication, and Server-Sent Events (SSE) streaming.
  * **AI Intelligence Service:** Python 3.11 FastAPI service orchestrating an autonomous ReAct agent with hybrid intent routing and pluggable LLM adapters (Ollama, Gemini, OpenAI).
  * **Database:** PostgreSQL 15 with `pg_trgm` fuzzy text matching and multi-tenant `store_id` partitioning.

---

## 2. Technology Stack Overview

| Layer | Technologies & Versions |
| :--- | :--- |
| **Backend** | Java 21, Spring Boot 3.3.4, Spring Data JPA, Spring Security 6, JJWT 0.12.5, Hibernate 6, Maven |
| **AI Service** | Python 3.11, FastAPI 0.110+, Pydantic v2.6, HTTPX 0.27+, Google Generative AI SDK, OpenAI SDK |
| **Frontend** | TypeScript 5.8, React 19.2, Vite 8.0, TailwindCSS v4, React Router 7, TanStack Query v5, Zustand v5 |
| **Database** | PostgreSQL 15 (Alpine), Docker Compose |
| **Infrastructure**| Docker, Docker Compose, Nginx Alpine, Telegram Bot API Webhook |

---

## 3. Documentation Index

The analysis in this directory provides complete, verified technical documentation:

1. [`01-project-overview.md`](./01-project-overview.md): Project inventory, directory hierarchy, languages, frameworks, dependencies, and build/test commands.
2. [`02-system-architecture.md`](./02-system-architecture.md): Overall system design, component boundaries, protocols, authentication layers, and threading.
3. [`03-module-map.md`](./03-module-map.md): Comprehensive module breakdown, package mapping, and module interaction matrix.
4. [`04-business-logic.md`](./04-business-logic.md): End-to-end tracing of 5 major business workflows (AI ReAct loop, Sanitary combo to POS, POS checkout, Order cancellation, Contractor debts).
5. [`05-database-schema.md`](./05-database-schema.md): Complete PostgreSQL schema specification, table groups, primary/foreign keys, multi-unit conversions, and indexes.
6. [`06-api-documentation.md`](./06-api-documentation.md): API documentation covering public client endpoints (Auth, POS, Orders, SSE chat) and the 10 internal tool endpoints.
7. [`07-technical-audit.md`](./07-technical-audit.md): Code quality evaluation, identified technical debts, security evaluation, and scalability bottlenecks.
8. [`08-critical-code-index.md`](./08-critical-code-index.md): Curated reference index of key classes, functions, and files across all subsystems.
9. **Diagrams:**
   * [`diagrams/system-architecture.mmd`](./diagrams/system-architecture.mmd): Mermaid diagram of the overall multi-tier architecture.
   * [`diagrams/module-dependencies.mmd`](./diagrams/module-dependencies.mmd): Mermaid diagram of cross-module dependencies.
   * [`diagrams/business-workflows.mmd`](./diagrams/business-workflows.mmd): Mermaid sequence diagram of the Voice Advisory -> AI Tool Execution -> POS Checkout workflow.

---

## 4. Key Source Code Locations

* **Spring Boot Gateway & SSE Stream:** [`backend/src/main/java/com/retail/assistant/controller/system/StoreChatGatewayController.java`](../backend/src/main/java/com/retail/assistant/controller/system/StoreChatGatewayController.java)
* **Internal Business API (10 Tools):** [`backend/src/main/java/com/retail/assistant/controller/internal/InternalBusinessApiController.java`](../backend/src/main/java/com/retail/assistant/controller/internal/InternalBusinessApiController.java)
* **Atomic POS Checkout:** [`backend/src/main/java/com/retail/assistant/controller/system/RetailCheckoutCompatController.java`](../backend/src/main/java/com/retail/assistant/controller/system/RetailCheckoutCompatController.java)
* **AI Orchestrator (ReAct Loop):** [`ai-service/app/agent/orchestrator.py`](../ai-service/app/agent/orchestrator.py)
* **Hybrid Intent Router:** [`ai-service/app/agent/hybrid_router.py`](../ai-service/app/agent/hybrid_router.py)
* **Multi-Provider LLM Adapters:** [`ai-service/app/llm/provider_adapter.py`](../ai-service/app/llm/provider_adapter.py)
* **AI Chat Page & Voice Input:** [`frontend/src/features/ai/pages/ChatBotPage.tsx`](../frontend/src/features/ai/pages/ChatBotPage.tsx)
* **AI-to-POS Import Action Card:** [`frontend/src/features/ai/components/AiChatComboActionCard.tsx`](../frontend/src/features/ai/components/AiChatComboActionCard.tsx)
* **POS Cart State Store:** [`frontend/src/features/orders/store/useOrderStore.ts`](../frontend/src/features/orders/store/useOrderStore.ts)

---

## 5. Recommended Reading Order for an External AI Analyst

To gain a deep understanding of this system without token overflow:

1. **Step 1:** Read [`README.md`](./README.md) and [`01-project-overview.md`](./01-project-overview.md) to understand project structure and technology choices.
2. **Step 2:** Study [`02-system-architecture.md`](./02-system-architecture.md) and view [`diagrams/system-architecture.mmd`](./diagrams/system-architecture.mmd) to grasp the request flow and microservice boundaries.
3. **Step 3:** Review [`04-business-logic.md`](./04-business-logic.md) and [`diagrams/business-workflows.mmd`](./diagrams/business-workflows.mmd) to trace how user intents trigger database tools and flow into POS checkout.
4. **Step 4:** Consult [`05-database-schema.md`](./05-database-schema.md) and [`06-api-documentation.md`](./06-api-documentation.md) for data models and API contracts.
5. **Step 5:** Read [`07-technical-audit.md`](./07-technical-audit.md) and [`08-critical-code-index.md`](./08-critical-code-index.md) before performing deep code inspections or code refactoring.

---

## 6. Known Analysis Limitations

* **Legacy Pet Domain Tables:** PostgreSQL initialization script retains certain legacy pet/service tables (`pets`, `services`, `service_bookings`) for backwards migration safety, although all active application code has completely transitioned to the electrical & plumbing retail domain (`products`, `product_unit_conversions`, `customer_projects`, `partner_debts`).
* **Dynamic Web Speech API:** The browser speech recognition uses the Web Speech API (`webkitSpeechRecognition`), which executes natively in the client's browser (Chrome, Edge, Safari) and cannot be unit-tested via headless Node.js without mocking.

