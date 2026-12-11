# 05. Database Schema & Persistence Architecture

## 1. Database Overview & Migration Model

* **Engine:** PostgreSQL 15.8 on Alpine Linux (`retail-postgres`).
* **Schema Files:**
  * Primary: [`docker/initdb/01-init-schema-v2.sql`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/docker/initdb/01-init-schema-v2.sql)
  * Secondary (in backend resources): [`backend/src/main/resources/db/schema-v2.sql`](file:///Users/luana/Ki%209/DATN/Applying%20Large%20Language%20Models%20to%20Build%20an%20AI%20Operations%20Assistant%20for%20Small%20Retailers/backend/src/main/resources/db/schema-v2.sql)
  * Seed Scripts: `seed_dien_nuoc_data.sql`, `seed_clean_rich_data.sql`
* **Extensions Used:**
  * `uuid-ossp`: For generating unique UUID identifiers.
  * `pg_trgm`: PostgreSQL trigram extension used for fast fuzzy text searching on product names and codes.
* **Multi-Tenancy Model:**
  * Logical isolation partitioned by `store_id` (Bigint / Integer) across all transactional, inventory, catalog, and audit tables.

---

## 2. Core Entity Relationship Groups

### Group A: System, Security & User Management

```sql
-- Roles defining granular capabilities
CREATE TABLE roles (
    id SERIAL PRIMARY KEY,
    code VARCHAR(50) UNIQUE NOT NULL,      -- 'STORE_OWNER', 'SALES_STAFF', 'WAREHOUSE_STAFF'
    name VARCHAR(100) NOT NULL,
    description TEXT,
    permissions JSONB DEFAULT '[]'::jsonb
);

-- Store profile information
CREATE TABLE store_profile (
    id SERIAL PRIMARY KEY,
    code VARCHAR(50) UNIQUE NOT NULL,      -- 'STORE-001'
    name VARCHAR(255) NOT NULL,
    phone VARCHAR(20),
    address TEXT,
    tax_code VARCHAR(50),
    currency VARCHAR(10) DEFAULT 'VND',
    timezone VARCHAR(50) DEFAULT 'Asia/Ho_Chi_Minh',
    logo_url VARCHAR(500),
    receipt_footer TEXT
);

-- Users (Staff and Store Owners)
CREATE TABLE users (
    id SERIAL PRIMARY KEY,
    username VARCHAR(100) UNIQUE NOT NULL,
    password_hash VARCHAR(255) NOT NULL,   -- BCrypt encrypted
    full_name VARCHAR(255) NOT NULL,
    email VARCHAR(255),
    phone VARCHAR(20),
    role_id INTEGER REFERENCES roles(id),
    store_id BIGINT REFERENCES store_profile(id),
    is_active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);

-- System Audit Logs
CREATE TABLE audit_logs (
    id SERIAL PRIMARY KEY,
    store_id BIGINT,
    user_id BIGINT REFERENCES users(id),
    action VARCHAR(100) NOT NULL,          -- 'CANCEL_ORDER', 'CREATE_ORDER', 'ADJUST_STOCK'
    entity_type VARCHAR(100) NOT NULL,      -- 'ORDER', 'PRODUCT', 'INVENTORY'
    entity_id VARCHAR(100) NOT NULL,
    details JSONB,
    ip_address VARCHAR(50),
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
```

### Group B: Catalog, Multi-Unit & Packaging Conversions

```sql
-- Hierarchical Product Categories
CREATE TABLE categories (
    id SERIAL PRIMARY KEY,
    parent_id INTEGER REFERENCES categories(id) ON DELETE SET NULL,
    code VARCHAR(50) UNIQUE NOT NULL,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    status VARCHAR(20) DEFAULT 'ACTIVE'
);

-- Products (Electrical, Plumbing, Sanitary, Hardware)
CREATE TABLE products (
    id SERIAL PRIMARY KEY,
    category_id INTEGER REFERENCES categories(id) ON DELETE SET NULL,
    sku_code VARCHAR(50) UNIQUE NOT NULL,
    barcode VARCHAR(100) UNIQUE,
    name VARCHAR(255) NOT NULL,
    image_url VARCHAR(500),
    description TEXT,
    weight NUMERIC(10,4) DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    store_id BIGINT DEFAULT 1,
    unit VARCHAR(50) DEFAULT 'Cái',        -- Base unit: Cái, Cuộn, Cây, Mét, Bao, Hộp
    cost_price DOUBLE PRECISION DEFAULT 0,
    selling_price DOUBLE PRECISION DEFAULT 0,
    min_stock_level INTEGER DEFAULT 10,
    category_name VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);

-- Multi-Unit Packaging Conversions (e.g. 1 Cuộn = 100 Mét; 1 Cây = 4 Mét)
CREATE TABLE IF NOT EXISTS product_unit_conversions (
    id SERIAL PRIMARY KEY,
    product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    base_unit VARCHAR(50) NOT NULL,        -- 'Mét'
    packaging_unit VARCHAR(50) NOT NULL,   -- 'Cuộn 100m'
    conversion_rate NUMERIC(12,4) NOT NULL,-- 100.0000
    is_default_sales_unit BOOLEAN DEFAULT false,
    created_at TIMESTAMP DEFAULT now()
);

-- Detailed Technical Specifications
CREATE TABLE IF NOT EXISTS product_specifications (
    id SERIAL PRIMARY KEY,
    product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    spec_name VARCHAR(100) NOT NULL,       -- 'Đường kính', 'Điện áp', 'Chất liệu'
    spec_value VARCHAR(255) NOT NULL,      -- 'Phi 27', '220V', 'Đồng thau'
    created_at TIMESTAMP DEFAULT now()
);
```

### Group C: Inventory, Stock Receipts & Warehousing

```sql
-- Physical Warehouse Locations
CREATE TABLE locations (
    id SERIAL PRIMARY KEY,
    store_id BIGINT DEFAULT 1,
    code VARCHAR(50) UNIQUE NOT NULL,      -- 'KHO-CHINH', 'KE-A1'
    name VARCHAR(255) NOT NULL,
    location_type VARCHAR(50) DEFAULT 'WAREHOUSE'
);

-- Real-time Stock Balances
CREATE TABLE inventory (
    id SERIAL PRIMARY KEY,
    store_id BIGINT DEFAULT 1,
    product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    location_id INTEGER REFERENCES locations(id) ON DELETE SET NULL,
    quantity DOUBLE PRECISION NOT NULL DEFAULT 0,
    reserved_quantity DOUBLE PRECISION NOT NULL DEFAULT 0,
    min_quantity INTEGER DEFAULT 5,
    max_quantity INTEGER DEFAULT 100,
    last_stock_date TIMESTAMP DEFAULT now()
);

-- Suppliers
CREATE TABLE suppliers (
    id SERIAL PRIMARY KEY,
    code VARCHAR(50) UNIQUE NOT NULL,      -- 'NCC-TIENPHONG', 'NCC-CADIVI'
    name VARCHAR(255) NOT NULL,
    phone VARCHAR(20),
    debt_amount DOUBLE PRECISION DEFAULT 0
);

-- Stock In Receipts (Nhập kho từ nhà cung cấp)
CREATE TABLE stock_receipts (
    id SERIAL PRIMARY KEY,
    store_id BIGINT DEFAULT 1,
    supplier_id INTEGER REFERENCES suppliers(id) ON DELETE RESTRICT,
    receipt_code VARCHAR(50) UNIQUE NOT NULL,
    receipt_date TIMESTAMP DEFAULT now(),
    total_amount DOUBLE PRECISION DEFAULT 0,
    paid_amount DOUBLE PRECISION DEFAULT 0,
    status VARCHAR(20) DEFAULT 'COMPLETED',
    notes TEXT
);

-- Stock Receipt Detail Lines
CREATE TABLE stock_receipt_detail (
    id SERIAL PRIMARY KEY,
    receipt_id INTEGER NOT NULL REFERENCES stock_receipts(id) ON DELETE CASCADE,
    product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    unit_id INTEGER,
    quantity DOUBLE PRECISION NOT NULL,
    unit_price DOUBLE PRECISION NOT NULL,
    total_price DOUBLE PRECISION NOT NULL
);

-- Complete Immutable Inventory Audit Log
CREATE TABLE inventory_log (
    id SERIAL PRIMARY KEY,
    store_id BIGINT DEFAULT 1,
    product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE CASCADE,
    unit_id INTEGER,
    change_type VARCHAR(30) NOT NULL,      -- 'SALE', 'PURCHASE', 'RETURN', 'ADJUSTMENT'
    quantity_change DOUBLE PRECISION NOT NULL,
    previous_quantity DOUBLE PRECISION NOT NULL,
    new_quantity DOUBLE PRECISION NOT NULL,
    reference_id VARCHAR(50),              -- Order Code or Receipt Code
    reference_type VARCHAR(50),
    notes TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT now()
);
```

### Group D: Sales Orders, POS & Vouchers

```sql
-- Customers & Construction Contractors
CREATE TABLE customers (
    id SERIAL PRIMARY KEY,
    store_id BIGINT DEFAULT 1,
    code VARCHAR(50) UNIQUE NOT NULL,
    name VARCHAR(255) NOT NULL,
    phone VARCHAR(20),
    debt_balance DOUBLE PRECISION DEFAULT 0,
    credit_limit DOUBLE PRECISION DEFAULT 0,
    customer_type VARCHAR(50) DEFAULT 'RETAIL' -- 'RETAIL', 'CONTRACTOR'
);

-- Sales Orders
CREATE TABLE sale_orders (
    id SERIAL PRIMARY KEY,
    store_id BIGINT DEFAULT 1,
    customer_id INTEGER REFERENCES customers(id) ON DELETE SET NULL,
    order_code VARCHAR(50) UNIQUE NOT NULL,
    total_amount DOUBLE PRECISION NOT NULL,
    discount_amount DOUBLE PRECISION DEFAULT 0,
    final_amount DOUBLE PRECISION NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'Completed', -- 'Completed', 'Cancelled', 'Pending'
    payment_status VARCHAR(20) NOT NULL DEFAULT 'Paid', -- 'Paid', 'Unpaid', 'Partial'
    order_type VARCHAR(30) DEFAULT 'Retail',
    cancel_reason TEXT,
    cancelled_by BIGINT REFERENCES users(id),
    cancelled_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now()
);

-- Order Items Detail
CREATE TABLE order_detail (
    id SERIAL PRIMARY KEY,
    order_id INTEGER NOT NULL REFERENCES sale_orders(id) ON DELETE CASCADE,
    product_id INTEGER NOT NULL REFERENCES products(id) ON DELETE RESTRICT,
    unit_id INTEGER,
    quantity INTEGER NOT NULL,
    unit_price DOUBLE PRECISION NOT NULL,
    line_total DOUBLE PRECISION NOT NULL
);

-- Order Payments
CREATE TABLE order_payments (
    id SERIAL PRIMARY KEY,
    order_id INTEGER NOT NULL REFERENCES sale_orders(id) ON DELETE CASCADE,
    payment_method VARCHAR(30) NOT NULL,   -- 'CASH', 'BANK_TRANSFER'
    amount DOUBLE PRECISION NOT NULL,
    payment_time TIMESTAMP DEFAULT now()
);
```

### Group E: Contractor Debt Accounts & Finance

```sql
-- Contractor Construction Projects
CREATE TABLE IF NOT EXISTS customer_projects (
    id SERIAL PRIMARY KEY,
    customer_id INTEGER NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    project_name VARCHAR(255) NOT NULL,
    project_address TEXT,
    status VARCHAR(30) DEFAULT 'ACTIVE',
    credit_limit NUMERIC(15,2) DEFAULT 50000000,
    current_debt NUMERIC(15,2) DEFAULT 0
);

-- Partner Debt Ledger (Công nợ thợ thầu)
CREATE TABLE IF NOT EXISTS partner_debts (
    id SERIAL PRIMARY KEY,
    store_id BIGINT DEFAULT 1,
    customer_id INTEGER NOT NULL REFERENCES customers(id) ON DELETE CASCADE,
    project_id INTEGER REFERENCES customer_projects(id) ON DELETE SET NULL,
    order_id INTEGER REFERENCES sale_orders(id) ON DELETE SET NULL,
    debt_amount NUMERIC(15,2) NOT NULL,
    paid_amount NUMERIC(15,2) DEFAULT 0,
    remaining_amount NUMERIC(15,2) NOT NULL,
    due_date DATE NOT NULL,
    status VARCHAR(30) DEFAULT 'ACTIVE',   -- 'ACTIVE', 'OVERDUE', 'SETTLED'
    created_at TIMESTAMP DEFAULT now()
);

-- Debt Repayment Receipts
CREATE TABLE IF NOT EXISTS debt_payments (
    id SERIAL PRIMARY KEY,
    debt_id INTEGER NOT NULL REFERENCES partner_debts(id) ON DELETE CASCADE,
    payment_amount NUMERIC(15,2) NOT NULL,
    payment_method VARCHAR(50) DEFAULT 'TIEN_MAT',
    notes TEXT,
    paid_at TIMESTAMP DEFAULT now(),
    received_by BIGINT REFERENCES users(id)
);

-- General Finance Ledger (Thu chi nội bộ)
CREATE TABLE finance_ledger (
    id SERIAL PRIMARY KEY,
    store_id BIGINT DEFAULT 1,
    entry_type VARCHAR(20) NOT NULL,       -- 'INCOME', 'EXPENSE'
    category VARCHAR(100) NOT NULL,        -- 'SALES', 'RENT', 'ELECTRICITY', 'SALARY'
    amount DOUBLE PRECISION NOT NULL,
    description TEXT,
    reference_code VARCHAR(50),
    created_by BIGINT REFERENCES users(id),
    entry_date TIMESTAMP DEFAULT now()
);
```

### Group F: AI Conversation & Tool Telemetry

```sql
CREATE TABLE ai_conversations (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    store_id BIGINT REFERENCES store_profile(id),
    session_id VARCHAR(100) NOT NULL,
    conversation_id VARCHAR(100) NOT NULL,
    title VARCHAR(255),
    user_id BIGINT REFERENCES users(id),
    turn_count INTEGER DEFAULT 0,
    created_at TIMESTAMP DEFAULT now(),
    updated_at TIMESTAMP DEFAULT now()
);

CREATE TABLE ai_messages (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    conversation_id UUID REFERENCES ai_conversations(id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL,             -- 'user', 'assistant', 'system'
    content TEXT NOT NULL,
    token_count INTEGER,
    created_at TIMESTAMP DEFAULT now()
);

CREATE TABLE ai_tool_calls (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    message_id UUID REFERENCES ai_messages(id) ON DELETE CASCADE,
    tool_name VARCHAR(100) NOT NULL,
    arguments_json JSONB,
    status VARCHAR(20) DEFAULT 'EXECUTED',
    created_at TIMESTAMP DEFAULT now()
);
```

---

## 3. Important Indexes & Constraints

| Table | Index Name | Index Type & Columns | Purpose |
| :--- | :--- | :--- | :--- |
| `products` | `idx_products_name_trgm` | `GIN (name gin_trgm_ops)` | Accelerates fuzzy search for plumbing/electrical product names. |
| `products` | `idx_products_sku` | `B-tree (sku_code)` | O(1) lookup during POS checkout and barcode entry. |
| `inventory` | `idx_inventory_product` | `B-tree (product_id)` | Fast balance check during checkout transaction. |
| `sale_orders` | `idx_sale_orders_created`| `B-tree (created_at DESC)` | Efficient sorting on order management pages. |
| `partner_debts` | `idx_partner_debts_status` | `B-tree (status, due_date)` | Instant retrieval of overdue contractor receivables. |
| `ai_conversations`| `idx_ai_conv_session` | `B-tree (session_id)` | Fast lookup of user chat sessions. |

