# 01. Project Overview & Repository Inventory

## 1. Project Summary & Business Domain

* **Project Name:** Applying Large Language Models to Build an AI Operations Assistant for Small Retailers (Mini ERP & AI Assistant).
* **Target Domain:** Smart Retail Management for Hardware, Electrical, Plumbing, and Sanitary Fixtures stores (Cửa hàng Vật tư Điện Nước & Thiết Bị Vệ Sinh SmartRetail), previously transitioned from a general retail/pet prototype.
* **Core Value Proposition:**
  1. Complete operational management for small retail store owners and retail staff (POS bán lẻ, quản lý kho đa đơn vị tính, quản lý giá bán/giá vốn, quản lý công nợ thợ thầu, dòng tiền thu chi).
  2. Integrated Conversational AI Operations Assistant powered by Large Language Models (LLMs) with strict function calling (tool execution), real-time business telemetry, voice input (Web Speech API), and one-click conversion from AI consultation to POS cart orders.
  3. Multi-tier security architecture separating public client requests, internal business tools, and external LLM inference providers.

---

## 2. Directory Hierarchy

```
Applying Large Language Models to Build an AI Operations Assistant for Small Retailers/
├── README.md                           # Project introduction, quick start, deployment notes
├── docker-compose.yml                  # Multi-container orchestration (db, backend, ai-service, frontend)
├── package.json                        # Root workspace npm scripts
├── seed_clean_rich_data.sql            # SQL seed script for test environments
├── seed_products_and_tx.sql            # SQL seed script for transactions and products
├── docs/                               # System specifications, SRS, ERD, architecture docs
│   ├── AI_AGENT_ARCHITECTURE.md        # AI Agent multi-turn orchestrator & guardrail design
│   ├── AI_AGENT_API.md                 # Internal business API specifications
│   ├── AI_AGENT_TOOLS.md               # 10 business tools definition & schemas
│   ├── AI_AGENT_SECURITY.md            # Multi-layer security, injection defense, token controls
│   ├── AI_AGENT_EVALUATION.md          # 50-test-case evaluation framework
│   ├── DIEN_NUOC_SPECIFICATION_AND_ROADMAP.md # Electrical & Plumbing domain transition specs
│   ├── SRS_DIEN_NUOC_V2.md             # Detailed Software Requirements Specification v2
│   ├── ERD.md                          # Entity relationship markdown documentation
│   └── schema.dbml                     # Database Markup Language schema
├── docker/
│   └── initdb/
│       └── 01-init-schema-v2.sql       # PostgreSQL initialization schema (DDL & seed data)
├── backend/                            # Spring Boot 3 Java Backend
│   ├── pom.xml                         # Maven dependencies and build plugins
│   ├── Dockerfile                      # Multi-stage Eclipse Temurin JDK 21 build
│   └── src/
│       ├── main/
│       │   ├── java/com/retail/assistant/
│       │   │   ├── RetailAssistantApplication.java # Spring Boot application entry point
│       │   │   ├── config/             # Spring configuration (DataLoader, WebMvcConfig)
│       │   │   ├── controller/         # REST Controllers (catalog, sales, inventory, finance, ai, system)
│       │   │   ├── domain/             # JPA Entities, Repositories, Domain Services
│       │   │   ├── dto/                # Data Transfer Objects, Requests, Responses, Mappers
│       │   │   └── security/           # Spring Security, JWT Token Provider, Auth Filter
│       │   └── resources/
│       │       ├── application.yml     # Application configuration & profiles
│       │       └── db/                 # SQL schemas & migration scripts
│       └── test/                       # JUnit 5 & Spring Boot integration tests
├── ai-service/                         # Python FastAPI AI Agent Service
│   ├── Dockerfile                      # Python 3.11 slim container build
│   ├── requirements.txt                # Python dependencies (FastAPI, Pydantic v2, httpx, etc.)
│   ├── prompts/
│   │   └── retail_assistant_v1.txt     # System prompt & domain operating principles
│   ├── training/
│   │   ├── Modelfile                   # Custom Ollama model configuration
│   │   └── retail_domain_dataset.jsonl # Fine-tuning / Few-shot evaluation dataset
│   ├── app/
│   │   ├── main.py                     # FastAPI application entry point & lifespan handler
│   │   ├── config.py                   # Pydantic Settings & environment variables
│   │   ├── api/                        # HTTP routers (health, chat)
│   │   ├── agent/                      # Core Agent Orchestrator, Hybrid Router, Context Manager, Validator
│   │   ├── clients/                    # Business API HTTP client with HMAC/Bearer token
│   │   ├── llm/                        # Multi-provider LLM adapters (Ollama, Gemini, OpenAI, Mock)
│   │   ├── schemas/                    # Pydantic v2 request/response & tool schemas
│   │   ├── security/                   # Internal token verification dependencies
│   │   └── tools/                      # 10 Tool definitions (sales, profit, inventory, restock, electrical)
│   └── tests/                          # Pytest test suite (unit tests, integration flows)
└── frontend/                           # React 19 + TypeScript SPA
    ├── package.json                    # Node dependencies and scripts
    ├── Dockerfile                      # Nginx production build & static serving
    ├── vite.config.ts                  # Vite 8 bundler configuration with TailwindCSS v4
    ├── tsconfig.json                   # TypeScript configuration
    └── src/
        ├── main.tsx                    # React application bootstrap entry point
        ├── App.tsx                     # Top-level application component & query providers
        ├── router/                     # React Router 7 route definitions
        ├── components/                 # Shared UI components (Radix primitives, Layout, Charts)
        ├── context/                    # React Contexts (PageTitleContext)
        ├── hooks/                      # Custom React hooks (debounce, responsive)
        ├── lib/                        # Axios / fetch HTTP clients, utility functions
        └── features/                   # Feature-sliced modules
            ├── ai/                     # AI Chat page, SSE stream client, Audio recorder, Action cards
            ├── orders/                 # Retail POS checkout, Sales order list, Order detail
            ├── inventory/              # Inventory levels, Stock receipts, Stock dispatch, Locations
            ├── product-management/     # Products catalog, Units conversion, Categories, Customers
            ├── cashflow/               # Cash fund management, Finance ledger, Debt tracking
            ├── dashboard/              # Executive KPI dashboard, Sales charts, Revenue statistics
            ├── settings/               # Employee accounts, Store profile, Role-based permissions
            └── auth/                   # Login, Token storage, Password update dialog
```

---

## 3. Programming Languages & Frameworks

| Tier | Language | Framework / Core Libraries | Runtime / Version |
| :--- | :--- | :--- | :--- |
| **Backend** | Java | Spring Boot 3.3.4, Spring Data JPA, Spring Security 6, Hibernate 6, JJWT 0.12.5 | Eclipse Temurin JDK 21 |
| **AI Service** | Python | FastAPI 0.110+, Pydantic v2.6+, HTTPX 0.27+, Google Generative AI SDK, OpenAI SDK | Python 3.11 Slim |
| **Frontend** | TypeScript | React 19.2+, Vite 8.0, TailwindCSS v4, React Router 7, TanStack Query v5, Zustand v5, Recharts 3 | Node.js 22 LTS / Nginx Alpine |
| **Database** | SQL / PL-pgSQL | PostgreSQL 15 (Alpine) with `pg_trgm` extension for text search | PostgreSQL 15.8 |

---

## 4. Dependencies & Package Managers

### Backend (`backend/pom.xml`)
* `org.springframework.boot:spring-boot-starter-web`: Embedded Tomcat servlet container & REST support.
* `org.springframework.boot:spring-boot-starter-data-jpa`: Object-relational mapping via Hibernate & Spring Repositories.
* `org.springframework.boot:spring-boot-starter-validation`: Jakarta Bean Validation (Hibernate Validator).
* `org.springframework.boot:spring-boot-starter-security`: Authentication, authorization, and stateless security filter chains.
* `io.jsonwebtoken:jjwt-api`, `jjwt-impl`, `jjwt-jackson` (v0.12.5): JSON Web Token creation and verification.
* `org.postgresql:postgresql`: PostgreSQL JDBC Driver.
* `com.h2database:h2`: In-memory SQL database for standalone testing and lightweight development.
* `org.springframework.boot:spring-boot-starter-test`: JUnit 5, Mockito, AssertJ, Spring Test.

### AI Service (`ai-service/requirements.txt`)
* `fastapi`: Async ASGI web framework.
* `uvicorn[standard]`: Lightning-fast ASGI web server implementation.
* `pydantic`: Data validation and schema enforcement using Python type hints (v2 syntax).
* `httpx`: Asynchronous HTTP client for interacting with the Spring Boot Business API.
* `google-generativeai`: Official Google Gemini SDK for Gemini 1.5 Flash / Gemini 2.0.
* `openai`: OpenAI client library (also used to interface with Ollama's OpenAI-compatible endpoint).
* `python-dotenv`: Environment variable loader from `.env` files.
* `pytest`, `pytest-asyncio`: Async unit and integration test runner.

### Frontend (`frontend/package.json`)
* `react`, `react-dom` (v19.2.4): Modern React component runtime.
* `react-router-dom` (v7.14.0): Declarative client-side routing.
* `@tanstack/react-query` (v5.96.2): Server state caching, background refetching, and pagination.
* `zustand` (v5.0.12): Lightweight client state management (used for POS cart `useOrderStore` and auth state).
* `@radix-ui/*`: Accessible unstyled UI primitives.
* `recharts` (v3.8.1): SVG chart visualization library.
* `lucide-react`: Modern icon set.
* `sonner`: Toast notification library.
* `browser-image-compression`: Client-side image preprocessing before upload.
* Development tooling: `vite` (v8.0.4), `@tailwindcss/vite` (v4.2.2), `vitest` (v4.1.4), `@testing-library/react`.

---

## 5. Application Entry Points

1. **Backend Entry Point:**
   * Class: `com.retail.assistant.RetailAssistantApplication` ([`RetailAssistantApplication.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/RetailAssistantApplication.java))
   * Annotation: `@SpringBootApplication`
   * Method: `public static void main(String[] args)` launches Tomcat on port `8080`.
2. **AI Service Entry Point:**
   * Script: `ai-service/app/main.py` ([`main.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/main.py))
   * Object: `app = FastAPI(...)`
   * Lifespan handler initializes tool registry (`init_all_tools()`) and starts Uvicorn server on port `8000`.
3. **Frontend Entry Point:**
   * Script: `frontend/src/main.tsx` ([`main.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/main.tsx))
   * Mounts React root component `<App />` to `#root` DOM element in `index.html`.

---

## 6. Environment Configurations

| Component | Config File / Mechanism | Key Variables & Defaults |
| :--- | :--- | :--- |
| **Docker Compose** | [`docker-compose.yml`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/docker-compose.yml) | Orchestrates services on default bridge network; maps host ports `5432`, `8080`, `8000`, `3000`/`5173`. |
| **Backend** | [`application.yml`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/resources/application.yml) | `SPRING_DATASOURCE_URL`, `AI_SERVICE_URL` (`http://ai-service:8000`), `INTERNAL_AUTH_TOKEN` (`retail-internal-secret-token-v1`), `JWT_SECRET`, `JWT_EXPIRATION_MS` (86400000ms / 24h). |
| **AI Service** | [`app/config.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/config.py) | `INTERNAL_AUTH_TOKEN`, `BUSINESS_API_BASE_URL` (`http://backend:8080/internal/api/v1/business`), `LLM_PROVIDER` (`ollama` / `gemini` / `openai` / `mock`), `OLLAMA_BASE_URL`, `MAX_TOOL_CALLS_PER_REQ` (5), `MAX_TURNS_PER_REQ` (3). |
| **Frontend** | Build-time env (`vite.config.ts`) | Reverse proxy routing `/api` -> `http://backend:8080`, or direct URL configuration via `getApiUrl()`. |

---

## 7. Build, Test & Deployment Processes

* **Local Docker Deployment:**
  ```bash
  docker compose up -d --build
  ```
  Containers instantiated: `retail-postgres`, `retail-backend`, `retail-ai-service`, `retail-frontend`.
* **Backend Build & Test:**
  ```bash
  cd backend && ./mvnw clean package -DskipTests
  ./mvnw test
  ```
* **AI Service Test:**
  ```bash
  cd ai-service && pytest tests/unit tests/integration -v
  ```
* **Frontend Build & Test:**
  ```bash
  cd frontend && npm run build
  npm test
  ```

---

## 8. Existing Documentation Inventory

The repository contains an unusually rich set of architectural and requirement documents in `docs/`:
1. `docs/DIEN_NUOC_SPECIFICATION_AND_ROADMAP.md`: Transition specification from pet store to plumbing/electrical materials store.
2. `docs/SRS_DIEN_NUOC_V2.md`: Functional requirements for catalog, inventory, multi-unit conversions, contractor debts, and POS.
3. `docs/AI_AGENT_ARCHITECTURE.md`: Technical specification of the ReAct multi-turn loop, hybrid intent router, context memory, and response validation.
4. `docs/AI_AGENT_TOOLS.md`: Detailed parameter schemas and return types for the 10 business tools.
5. `docs/AI_AGENT_SECURITY.md`: Security controls against prompt injection, unauthorized tool execution, and data leaks.
6. `docs/AI_AGENT_EVALUATION.md`: 50 golden test cases measuring tool selection accuracy, latency, and hallucination rates.
7. `docs/ERD.md` & `docs/schema.dbml`: Entity-Relationship diagrams and table constraints.

