# AssetPulse MCP

Precision-first FinTech microservice in **Java 21 + Spring Boot 3** (`BigDecimal` EUR pricing, P&L, and allocation analytics) paired with a decoupled **Python 3.11+ Model Context Protocol (MCP)** server.
Bridges AI agents (Antigravity, Claude Desktop, Cursor) to live portfolio intelligence with strict schema validation, resilient market-data fallbacks, and zero floating-point drift.

---

## System Architecture

```text
+---------------+   JSON-RPC (stdio / HTTP)   +------------------------+   HTTP REST / JSON   +----------------------------------+
|   AI Agent    | <-------------------------> |  /mcp-server (Python)  | -------------------> |  /asset-service (Java 21 / SB3)  |
| (IDE / Host)  |                             |  FastMCP + Pydantic v2 |                      |  Controller -> Service -> Repo   |
+---------------+                             +------------------------+                      +----------------+-----------------+
                                                                                                               |
                                                                                      +------------------------+------------------------+
                                                                                      | JPA / JDBC                                      | Spring RestClient
                                                                                      v                                                 v
                                                                             +-----------------+                               +-----------------+
                                                                             |  PostgreSQL 16  |                               |  CoinGecko API  |
                                                                             | (H2 in tests)   |                               | (+ Mock Fallback|
                                                                             +-----------------+                               +-----------------+
```

### Architectural Layers & Design Decisions

1. **Agent Gateway (`/mcp-server` — Python 3.11+, FastMCP, Pydantic v2, `httpx`)**
   - **Decoupled Anti-Corruption Layer**: Isolates LLM tool-calling concerns from core ledger/pricing persistence.
   - **Zero Untrusted JSON**: Parses raw backend bytes via `model_validate_json` into `extra="forbid"`, `Decimal`-backed Pydantic v2 models (`models.py`) before exposing results to the agent.
   - **Graceful Degradation**: Maps timeouts, connection failures, `404` unknown tickers, and schema mismatches (`client.py`) into structured `ToolErrorResponse` payloads so agent loops can reason about errors instead of crashing.
   - **Dual Transport**: Runs over `stdio` for local IDE processes and `streamable-http` (`:8000/mcp`) inside Docker Compose.

2. **Financial Core (`/asset-service` — Java 21, Spring Boot 3.5, Spring Data JPA)**
   - **Clean Layered Boundaries**:
     - `controller`: Thin `/api/v1` REST controllers (`AssetController`, `PortfolioController`) + `@RestControllerAdvice` (`GlobalExceptionHandler`) returning uniform `ApiErrorResponse` JSON (`400`, `404`, `500`).
     - `dto`: Immutable Java 21 `record` contracts with `jakarta.validation` (`@Positive`, `@NotBlank`); JPA `@Entity` classes never leak outside the service layer.
     - `service`: Transactional domain logic (`AssetService`, `PortfolioService`) computing market value, cost basis, unrealized P&L (EUR & `%`), and allocation weights strictly with `BigDecimal` (`RoundingMode.HALF_UP`).
     - `provider`: `AssetPriceProvider` strategy implemented by `CoinGeckoPriceProvider` (Spring `RestClient`), resolving live EUR crypto quotes (`BTC`, `ETH`, `SOL`, `ADA`, `DOT`, `XRP`) with deterministic `mock-fallback` on timeouts/rate-limits, plus mock equities (`AAPL`, `AAPL-MOCK`, `MSFT`, `NVDA`).
     - `repository` & `entity`: `Asset` (normalized latest quote cache) and `Holding` (unique symbol position state).

3. **Persistence & Container Orchestration**
   - **PostgreSQL 16** in production (`docker-compose.yml` with `pg_isready` and OpenAPI readiness healthchecks ordering startup: `postgres` -> `asset-service` -> `mcp-server`).
   - **H2 (`MODE=PostgreSQL`)** scoped strictly to `test` so `mvn test` runs 100% offline with zero external infrastructure.

---

## Repository Structure

```text
assetpulse-mcp/
├── asset-service/                  # Java 21 + Spring Boot 3.5 microservice
│   ├── Dockerfile                  # Multi-stage Maven build -> Eclipse Temurin 21 JRE Alpine
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/assetpulse/asset/
│       │   ├── config/             # RestClient timeouts & OpenAPI metadata
│       │   ├── controller/         # /api/v1 REST endpoints
│       │   ├── dto/                # Java 21 record request/response DTOs
│       │   ├── entity/             # JPA @Entity classes (Asset, Holding)
│       │   ├── exception/          # @RestControllerAdvice + domain exceptions
│       │   ├── provider/           # AssetPriceProvider & CoinGeckoPriceProvider
│       │   ├── repository/         # Spring Data JPA repositories
│       │   └── service/            # BigDecimal pricing & portfolio valuation logic
│       └── test/                   # JUnit 5, Mockito, MockMvc, and H2 integration tests
├── mcp-server/                     # Python 3.11+ MCP server
│   ├── Dockerfile                  # python:3.11-slim non-root runtime
│   ├── pyproject.toml
│   ├── src/assetpulse_mcp/
│   │   ├── models.py               # Strict Decimal-backed Pydantic v2 schemas
│   │   ├── client.py               # Async httpx client & structured error mapping
│   │   └── server.py               # FastMCP tools + stdio / streamable-http entrypoint
│   ├── tests/test_mcp_server.py    # pytest async unit tests (httpx.MockTransport)
│   └── test_mcp_client.py          # End-to-end stdio MCP client smoke script
└── docker-compose.yml              # Full stack: Postgres 16 + Asset Service + MCP Server
```

---

## Contracts

### REST API (`/asset-service` — `http://localhost:8080`)

| Method | Endpoint | Purpose |
| :--- | :--- | :--- |
| `GET` | `/api/v1/assets/{symbol}` | Refresh normalized EUR quote, persist to `assets`, return `AssetQuoteResponse`. |
| `POST` | `/api/v1/portfolio/holdings` | Validate positive `quantity` & `avgBuyPriceEur`, upsert holding (`201` insert / `200` update). |
| `GET` | `/api/v1/portfolio/summary` | Compute `totalValueEur`, `totalCostBasisEur`, `unrealizedPnlEur`, `unrealizedPnlPct`, and per-asset `allocationPct`. |
| `GET` | `/swagger-ui.html` | Interactive OpenAPI 3 documentation. |

### MCP Tools (`/mcp-server`)

| Tool | Signature | Purpose |
| :--- | :--- | :--- |
| `get_asset_quote` | `(symbol: str)` | Fetch and validate normalized EUR price, source, and timestamp for `symbol`. |
| `get_portfolio_summary` | `()` | Return validated portfolio totals, unrealized P&L, and holdings breakdown. |
| `check_concentration_risk` | `(max_weight_pct: float = 40.0)` | Flag holdings exceeding `max_weight_pct` with exact excess-weight metrics. |

---

## Quickstart

```bash
cp .env.example .env
docker compose up -d --build
```

```bash
# Fetch quote & add holdings
curl -s http://localhost:8080/api/v1/assets/BTC
curl -s -X POST http://localhost:8080/api/v1/portfolio/holdings \
  -H "Content-Type: application/json" \
  -d '{"symbol":"BTC","quantity":0.50,"avgBuyPriceEur":72000.00}'
curl -s -X POST http://localhost:8080/api/v1/portfolio/holdings \
  -H "Content-Type: application/json" \
  -d '{"symbol":"ETH","quantity":4.00,"avgBuyPriceEur":2900.00}'

# Query portfolio summary via REST or via MCP stdio client
curl -s http://localhost:8080/api/v1/portfolio/summary
mcp-server/.venv/bin/python mcp-server/test_mcp_client.py
```

Tear down containers:
```bash
docker compose down
```

### Connect to Antigravity / Claude Desktop / Cursor

Add to `~/.gemini/config/mcp_config.json` (Antigravity), `claude_desktop_config.json`, or `.cursor/mcp.json`:

```json
{
  "mcpServers": {
    "assetpulse": {
      "command": "/ABSOLUTE/PATH/TO/assetpulse-mcp/mcp-server/.venv/bin/assetpulse-mcp",
      "env": {
        "ASSET_SERVICE_URL": "http://localhost:8080"
      }
    }
  }
}
```

---

## Running Automated Tests Offline

```bash
# Java 21 + Spring Boot 3 (11 JUnit 5 / Mockito / MockMvc / H2 tests)
mvn -f asset-service/pom.xml test

# Python 3.11+ MCP server (6 pytest async tests with mocked httpx)
mcp-server/.venv/bin/pytest -v mcp-server
```
