# 06. API Documentation & Interface Contracts

## 1. Authentication & API Conventions

* **Client Authentication:** HTTP Header `Authorization: Bearer <JWT>` (HMAC-SHA256).
* **Internal Microservice Authentication:** HTTP Headers `X-Internal-Token: <token>` and `X-Store-Id: <store_id>`.
* **Standard Response Envelope (Backend):**
  ```json
  {
    "success": true,
    "data": { ... },
    "error": null,
    "timestamp": 1794481200000
  }
  ```
* **Standard Error Envelope (Backend):**
  ```json
  {
    "success": false,
    "error": "UNAUTHORIZED | FORBIDDEN | BAD_REQUEST | NOT_FOUND",
    "message": "Chi tiết lỗi bằng tiếng Việt"
  }
  ```

---

## 2. Public Client REST & SSE Endpoints

### A. Authentication Module (`AuthController.java`)

| Method | Path | Auth | Request Body | Response Body |
| :--- | :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/auth/login` | None | `{ "username": "admin", "password": "..." }` | `{ "token": "jwt...", "user": { "id": 10, "username": "admin", "fullName": "Nguyễn Thị Lan", "role": "STORE_OWNER" } }` |
| `POST` | `/api/v1/auth/change-password` | Bearer JWT | `{ "oldPassword": "...", "newPassword": "..." }` | `{ "success": true, "message": "Đổi mật khẩu thành công" }` |
| `POST` | `/api/v1/auth/logout` | Bearer JWT | None | `{ "success": true }` |

---

### B. AI Chat Gateway Module (`StoreChatGatewayController.java`)

#### 1. Stream Chat with AI (SSE)
* **Endpoint:** `POST /api/v1/ai/chat/stream`
* **Headers:** `Accept: text/event-stream`, `X-Store-Code: STORE-001` (optional, default `STORE-001`)
* **Request Payload:**
  ```json
  {
    "query": "nhà vệ sinh 15 m2 thì nên mua gì",
    "conversationId": "4cf5db60-1bdf-43e3-b124-92fdf71dc400",
    "interactionMode": "auto"
  }
  ```
* **Server-Sent Events Emitted:**
  1. `event: progress`
     ```json
     data: {"type": "tool_call", "tool": "query_db", "step": 1, "message": "Đang kết nối AI và phân tích dữ liệu..."}
     ```
  2. `event: progress`
     ```json
     data: {"type": "tool_result", "tool": "recommend_sanitary_combo", "step": 2, "message": "Đã truy xuất dữ liệu từ: recommend_sanitary_combo"}
     ```
  3. `event: delta` (repeated in 15-25ms slices for Typewriter animation):
     ```
     data: Dành cho nhà vệ sinh có diện tích 15 m², tôi đề xuất:
     ```
  4. `event: done`
     ```json
     data: {}
     ```

#### 2. Get Current Store Identity
* **Endpoint:** `GET /api/v1/store/current`
* **Response:**
  ```json
  {
    "store_id": 1,
    "code": "STORE-001",
    "name": "Cửa hàng Vật tư Điện Nước & Thiết Bị Vệ Sinh SmartRetail",
    "currency": "VND",
    "timezone": "Asia/Ho_Chi_Minh"
  }
  ```

---

### C. POS & Sales Module (`PosProductCompatController.java`, `RetailCheckoutCompatController.java`, `GeneralCompatController.java`)

#### 1. POS Product Search & Multi-Unit Catalog
* **Endpoint:** `GET /api/v1/pos/products`
* **Query Parameters:** `search` (string), `categoryId` (int), `page` (int, default 1), `limit` (int, default 40)
* **Response Payload:**
  ```json
  {
    "items": [
      {
        "productId": 11,
        "productName": "Ống nhựa PVC-U Tiền Phong Phi 27 C2 dày 1.8mm (Cây 4m)",
        "skuCode": "DN-TP-PVC27",
        "barcode": "89360011",
        "unitId": 1,
        "unitName": "Cây",
        "unitPrice": 18000,
        "availableQty": 150.0,
        "availableUnits": [
          { "unitId": 1, "unitName": "Cây", "conversionRate": 1.0, "price": 18000, "isBase": true },
          { "unitId": 2, "unitName": "Mét", "conversionRate": 0.25, "price": 4500, "isBase": false }
        ]
      }
    ]
  }
  ```

#### 2. Atomic Retail Checkout
* **Endpoint:** `POST /api/v1/retail/checkout`
* **Auth:** Bearer JWT (Staff or Owner)
* **Request Payload:**
  ```json
  {
    "customerId": 1,
    "lines": [
      {
        "productId": 1,
        "unitId": 1,
        "quantity": 1,
        "unitPrice": 1650000
      },
      {
        "productId": 4,
        "unitId": 1,
        "quantity": 1,
        "unitPrice": 720000
      }
    ],
    "discountAmount": 118500,
    "paymentMethod": "CASH",
    "notes": "Combo thiết bị vệ sinh tư vấn từ AI"
  }
  ```
* **Response Payload:**
  ```json
  {
    "success": true,
    "orderId": 24,
    "orderCode": "ORD-20261112-0024",
    "totalAmount": 2370000,
    "discountAmount": 118500,
    "finalAmount": 2251500,
    "status": "Completed"
  }
  ```

#### 3. Cancel Sales Order
* **Endpoint:** `POST /api/v1/orders/{id}/cancel`
* **Auth:** Bearer JWT (Staff or Owner)
* **Request Payload:**
  ```json
  {
    "reason": "Khách đổi ý sang thương hiệu khác"
  }
  ```
* **Response Payload:**
  ```json
  {
    "success": true,
    "orderId": 24,
    "status": "Cancelled",
    "cancelledBy": "Trần Văn Minh (Nhân viên)",
    "cancelledAt": "2026-11-12T12:00:00",
    "cancelReason": "Khách đổi ý sang thương hiệu khác"
  }
  ```

---

### D. Contractor Debts Module (`ContractorDebtController.java`)

#### 1. List Contractor Debts
* **Endpoint:** `GET /api/v1/contractor-debts`
* **Query Parameters:** `status` (`ALL` | `ACTIVE` | `OVERDUE`), `customerId` (int)
* **Response Payload:**
  ```json
  [
    {
      "debtId": 1,
      "customerName": "Thợ điện Nguyễn Văn B",
      "projectName": "Công trình Biệt thự KĐT Nam Cường",
      "debtAmount": 12500000,
      "paidAmount": 4000000,
      "remainingAmount": 8500000,
      "dueDate": "2026-10-15",
      "daysOverdue": 28,
      "riskLevel": "WARNING"
    }
  ]
  ```

#### 2. Record Debt Repayment
* **Endpoint:** `POST /api/v1/contractor-debts/{id}/pay`
* **Request Payload:**
  ```json
  {
    "paymentAmount": 5000000,
    "paymentMethod": "TIEN_MAT",
    "notes": "Thanh toán đợt 2 vật tư điện"
  }
  ```

---

## 3. Internal Service-to-Service REST Contracts

### A. AI Service Endpoint (`ai-service/app/api/chat.py`)
* **Endpoint:** `POST /internal/v1/ai/chat`
* **Required Header:** `X-Internal-Token: retail-internal-secret-token-v1`
* **Request Structure (`ChatRequest`):**
  ```json
  {
    "message": "nhà vệ sinh 15 m2 thì nên mua gì",
    "session_id": "4cf5db60-1bdf-43e3-b124-92fdf71dc400",
    "request_id": "c07b8093-a91f-41d0-b430-2879e9a56d21",
    "context": {
      "timezone": "Asia/Ho_Chi_Minh"
    }
  }
  ```
* **Response Structure (`ChatResponse`):**
  ```json
  {
    "request_id": "c07b8093-a91f-41d0-b430-2879e9a56d21",
    "session_id": "4cf5db60-1bdf-43e3-b124-92fdf71dc400",
    "status": "completed",
    "answer": "Dành cho nhà vệ sinh có diện tích 15 m², tôi đề xuất kết hợp các sản phẩm sau: ...",
    "intent": "recommend_sanitary_combo",
    "tool_calls": [
      {
        "name": "recommend_sanitary_combo",
        "arguments": { "color": "Trắng tuyết", "installation_type": "Đặt bàn" },
        "status": "success",
        "data": { ... }
      }
    ]
  }
  ```

---

### B. Spring Boot 10 Internal Tool Endpoints (`InternalBusinessApiController.java`)

All 10 endpoints require:
* `X-Internal-Token: retail-internal-secret-token-v1`
* `X-Store-Id: 1`
* Base Path: `/internal/api/v1/business`

| Endpoint | Method | Parameters | Business Logic |
| :--- | :--- | :--- | :--- |
| `/sales-summary` | `POST` | `{ "start_date": "YYYY-MM-DD", "end_date": "YYYY-MM-DD" }` | Returns total revenue, completed orders count, average order value. |
| `/profit-summary` | `POST` | `{ "start_date": "YYYY-MM-DD", "end_date": "YYYY-MM-DD" }` | Calculates revenue minus cost of goods sold (COGS) and operational expenses. |
| `/top-products` | `POST` | `{ "start_date": "...", "end_date": "...", "limit": 5 }` | Ranks top products by sold quantity and generated revenue. |
| `/inventory-status` | `POST` | `{ "status": "ALL" \| "LOW" \| "OUT_OF_STOCK" }` | Returns warehouse items grouped into normal, low stock, and stock-out alerts. |
| `/slow-moving-products` | `POST` | `{ "threshold_days": 60, "limit": 10 }` | Identifies capital tied up in products with zero sales in the last N days. |
| `/expense-summary` | `POST` | `{ "start_date": "...", "end_date": "...", "category": "..." }` | Aggregates store operational overheads (điện, nước, mặt bằng, nhân công). |
| `/restock-suggestions` | `POST` | `{ "planning_days": 14, "lookback_days": 30 }` | Applies formula `(Velocity * PlanningDays) + MinStock - CurrentStock`. |
| `/search-products` | `POST` | `{ "query": "dây cadivi 2.5", "limit": 10 }` | Full-text trigram query on products, units, specs, and packaging conversions. |
| `/contractor-debts` | `POST` | `{ "status": "ALL" \| "ACTIVE" \| "OVERDUE", "limit": 10 }` | Fetches contractor balances, overdue days, project locations, and risk ratings. |
| `/sanitary-combo` | `POST` | `{ "color": "Trắng tuyết", "installation_type": "Đặt bàn" }` | Generates bathroom fixture package, tile advice, and 5% combo discount. |

