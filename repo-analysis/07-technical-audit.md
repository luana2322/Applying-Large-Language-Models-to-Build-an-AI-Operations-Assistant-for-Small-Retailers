# 07. Technical Audit, Code Quality & Architecture Review

## 1. Executive Technical Assessment

The codebase represents a practical, functional, and modern implementation of a specialized vertical AI assistant integrated with an ERP backbone. The combination of Spring Boot 3, FastAPI, PostgreSQL, and React 19 demonstrates high technical competence, particularly in:
* Handling real-time streaming LLM responses with typewriter pacing.
* Implementing a deterministic fallback router (Hybrid Intent Router) to minimize token consumption and response latency.
* Enforcing strict tool execution isolation via an internal authenticated API.

However, several architectural debts, query inefficiencies, and threading antipatterns exist that must be monitored as traffic scales.

---

## 2. Code Quality & Architectural Observations

### A. Strengths

1. **Pluggable LLM Provider Abstraction ([`ai-service/app/llm/provider_adapter.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/llm/provider_adapter.py)):**
   * The `BaseLLMAdapter` interface decouples the agent reasoning loop from external model APIs. Switching between local Ollama (`qwen2.5:7b`), Google Cloud Gemini 1.5/2.0, OpenAI `gpt-4o-mini`, or a local `MockLLMAdapter` requires only an environment variable change (`LLM_PROVIDER`), enabling offline testing and flexible hosting.
2. **Deterministic Hybrid Intent Routing ([`ai-service/app/agent/hybrid_router.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/agent/hybrid_router.py)):**
   * High-frequency retail inquiries (e.g. daily sales summary, low stock warning, sanitary fixture combo recommendation) bypass the initial LLM reasoning turn via regex patterns. This reduces turn-1 latency from ~2.5s down to <300ms and cuts token consumption by 50%.
3. **Response Sanitization & Guardrails ([`ai-service/app/agent/response_validator.py`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/ai-service/app/agent/response_validator.py)):**
   * Output text is scrubbed before reaching the gateway: removes hallucinated external markdown URLs, normalizes unstructured numbers to standard Vietnamese currency (`đ`/`VND`), and masks internal database exception traces to prevent information disclosure.
4. **Seamless Voice-to-Cart UX ([`ChatBotPage.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/ai/pages/ChatBotPage.tsx) + [`AiChatComboActionCard.tsx`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/frontend/src/features/ai/components/AiChatComboActionCard.tsx)):**
   * Leverages browser-native Web Speech API (`vi-VN`) with zero server overhead and streams spoken Vietnamese in real-time. Action card converts conversational recommendations directly into a POS order with a 5% combo discount in 1 click.

---

### B. Identified Technical Debt & Antipatterns

#### 1. In-Memory Catalog Query Filtering (Performance Bottleneck)
* **Location:** [`backend/src/main/java/com/retail/assistant/controller/catalog/PosProductCompatController.java#L30-L75`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/catalog/PosProductCompatController.java#L30-L75)
* **Observation:**
  ```java
  List<Product> all = productRepository.findAll();
  List<Map<String, Object>> convRows = jdbcTemplate.queryForList("SELECT ... FROM product_unit_conversions");
  List<Map<String, Object>> stockRows = jdbcTemplate.queryForList("SELECT product_id, COALESCE(SUM(quantity), 0) FROM inventory GROUP BY product_id");
  ```
  The controller fetches **all** products into JVM heap memory, loads all conversion records, and performs filtering, text searching, and pagination in Java loops rather than delegating pagination to PostgreSQL.
* **Risk:** For a catalog with >10,000 SKUs, this will cause memory pressure, GC pauses, and elevated response times during peak cashier checkout hours.
* **Remediation:** Replace with a single paginated SQL query using `LIMIT ? OFFSET ?` with `LEFT JOIN` and `GROUP BY` at the database level.

#### 2. Unmanaged Thread Spawning on SSE Endpoint (Scalability Risk)
* **Location:** [`backend/src/main/java/com/retail/assistant/controller/system/StoreChatGatewayController.java#L68-L139`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/system/StoreChatGatewayController.java#L68-L139)
* **Observation:**
  ```java
  new Thread(() -> { ... }).start();
  ```
  Every incoming SSE request creates an OS thread manually via `new Thread()`.
* **Risk:** High concurrent client connections can exhaust JVM thread stack memory (`java.lang.OutOfMemoryError: unable to create new native thread`).
* **Remediation:** Configure a managed Spring `ThreadPoolTaskExecutor` or migrate to Java 21 Virtual Threads (`spring.threads.virtual.enabled=true`).

#### 3. Dual Architecture & Compatibility Controllers (Separation of Concerns)
* **Location:** Multiple `*CompatController.java` classes (`PosProductCompatController`, `GeneralCompatController`, `RetailCheckoutCompatController`, `FullOperationsCompatController`) coexist alongside standard CRUD controllers (`ProductController`, `OrderController`).
* **Observation:** Compatibility controllers contain raw `JdbcTemplate` queries and direct business logic bypassing the domain service layer (`SalesService`, `InventoryService`).
* **Risk:** Increases maintenance complexity; bug fixes applied in service classes may not reflect in compat endpoints.

#### 4. Monolithic Internal Business API Controller
* **Location:** [`backend/src/main/java/com/retail/assistant/controller/internal/InternalBusinessApiController.java`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/java/com/retail/assistant/controller/internal/InternalBusinessApiController.java)
* **Observation:** All 10 AI tool endpoints are implemented in a single 351-line controller. Several methods (e.g. `/search-products`, `/contractor-debts`, `/sanitary-combo`) contain embedded multi-line SQL strings and manual entity mapping.
* **Remediation:** Refactor into dedicated tool service delegates (`AiSearchService`, `AiDebtService`, `AiSanitaryService`).

---

## 3. Security Audit & Findings

| Security Area | Implementation Status | Evaluation & Risk Level | Evidence & Recommendation |
| :--- | :--- | :--- | :--- |
| **Authentication** | Stateless JWT (HS256) | **PASS (Low Risk)** | Correctly validates expiration, claims, and signature in `JwtAuthenticationFilter`. |
| **Password Storage**| BCrypt Hashing | **PASS (Low Risk)** | Uses `BCryptPasswordEncoder` configured in `SecurityConfig`. |
| **Service-to-Service**| Pre-shared secret header | **PASS (Low Risk)** | `X-Internal-Token` and `X-Store-Id` required on all `/internal/**` routes. |
| **CORS Policy** | `allowedOriginPatterns("*")` | **WARNING (Medium Risk)** | Configured with wildcard origin and `allowCredentials = true`. In production, restrict to verified domain names. |
| **Rate Limiting** | None | **WARNING (Medium Risk)** | No rate limit on `/api/v1/auth/login` or `/api/v1/ai/chat/stream`. Add Nginx `limit_req_zone` or bucket4j filter. |
| **SQL Injection** | Parameterized queries | **PASS (Low Risk)** | Hibernate JPA parameters and `JdbcTemplate` prepared statements are used; no string concatenation found in SQL execution. |
| **Prompt Injection** | Prompt isolation & validation | **PASS (Low Risk)** | Tool inputs strictly validated by Pydantic v2 schemas; tool registry strictly rejects unregistered calls. |

---

## 4. Scalability & Operational Readiness

* **Horizontal Scaling:**
  * Backend and AI Service are completely stateless and can scale horizontally behind a load balancer (e.g. AWS ALB, Nginx).
  * Chat sessions are persisted in PostgreSQL, enabling round-robin routing between backend nodes.
* **Database Scaling:**
  * PostgreSQL currently runs as a single container instance. For high-volume production, separate read replicas and connection pooling (PgBouncer / HikariCP tuning) are recommended.
* **LLM Inference Scaling:**
  * For self-hosted deployments (Ollama), GPU VRAM constraints determine concurrency. In cloud mode (Gemini 1.5 Flash), API rate limits are the primary bottleneck.

