"""FastMCP server exposing typed AssetPulse portfolio and pricing tools."""

from __future__ import annotations

import math
import os
from decimal import Decimal, ROUND_HALF_UP
from typing import Any

try:
    from mcp.server.mcpserver import MCPServer as FastMCP
except ImportError:  # pragma: no cover - mcp 1.x fallback
    from mcp.server.fastmcp import FastMCP

from assetpulse_mcp.client import AssetServiceClient, AssetServiceClientError
from assetpulse_mcp.models import (
    ConcentrationAlert,
    ConcentrationRiskReport,
    ToolErrorResponse,
)

TWO_PLACES = Decimal("0.01")

mcp = FastMCP("AssetPulse")

_client_override: AssetServiceClient | None = None


def set_client_override(client: AssetServiceClient | None) -> None:
    """Inject a custom AssetServiceClient (used by unit tests)."""
    global _client_override
    _client_override = client


def _get_client() -> AssetServiceClient:
    return _client_override if _client_override is not None else AssetServiceClient()


@mcp.tool()
async def get_asset_quote(symbol: str) -> dict[str, Any]:
    """Fetch the latest normalized EUR market quote for an asset symbol (e.g. BTC, ETH, SOL, AAPL-MOCK).

    Calls GET /api/v1/assets/{symbol} on asset-service, persists the refreshed quote,
    and returns strictly validated symbol, name, EUR price, data source, and timestamp.
    """
    try:
        quote = await _get_client().get_asset_quote(symbol)
        return quote.model_dump(mode="json")
    except AssetServiceClientError as exc:
        return exc.to_error_response().model_dump(mode="json", exclude_none=True)


@mcp.tool()
async def get_portfolio_summary() -> dict[str, Any]:
    """Fetch the complete portfolio valuation, unrealized P&L (EUR and %), and per-asset allocations.

    Calls GET /api/v1/portfolio/summary on asset-service and validates all financial figures
    through strict Decimal-backed Pydantic v2 models before returning.
    """
    try:
        summary = await _get_client().get_portfolio_summary()
        return summary.model_dump(mode="json")
    except AssetServiceClientError as exc:
        return exc.to_error_response().model_dump(mode="json", exclude_none=True)


@mcp.tool()
async def check_concentration_risk(max_weight_pct: float = 40.0) -> dict[str, Any]:
    """Analyze portfolio holdings and flag any asset whose allocation exceeds max_weight_pct.

    Args:
        max_weight_pct: Maximum allowed single-asset allocation percentage (0 < max_weight_pct <= 100).
            Defaults to 40.0%.

    Returns:
        A structured concentration risk report listing any over-concentrated positions and excess weights.
    """
    if not math.isfinite(max_weight_pct) or max_weight_pct <= 0 or max_weight_pct > 100:
        return ToolErrorResponse(
            error_code="INVALID_INPUT",
            message="max_weight_pct must be a finite number strictly greater than 0 and at most 100.",
        ).model_dump(mode="json", exclude_none=True)

    threshold = Decimal(str(max_weight_pct)).quantize(TWO_PLACES, rounding=ROUND_HALF_UP)

    try:
        portfolio = await _get_client().get_portfolio_summary()
    except AssetServiceClientError as exc:
        return exc.to_error_response().model_dump(mode="json", exclude_none=True)

    alerts: list[ConcentrationAlert] = []
    for holding in sorted(portfolio.holdings, key=lambda h: h.allocation_pct, reverse=True):
        if holding.allocation_pct > threshold:
            allocation = holding.allocation_pct.quantize(TWO_PLACES, rounding=ROUND_HALF_UP)
            excess = (holding.allocation_pct - threshold).quantize(TWO_PLACES, rounding=ROUND_HALF_UP)
            market_value = holding.market_value_eur.quantize(TWO_PLACES, rounding=ROUND_HALF_UP)
            alerts.append(
                ConcentrationAlert(
                    symbol=holding.symbol,
                    name=holding.name,
                    allocation_pct=allocation,
                    max_weight_pct=threshold,
                    excess_weight_pct=excess,
                    market_value_eur=market_value,
                )
            )

    if not portfolio.holdings:
        summary_text = "Portfolio is empty; no concentration risk."
    elif alerts:
        top = ", ".join(
            f"{a.symbol} at {a.allocation_pct}% (+{a.excess_weight_pct}% over limit)"
            for a in alerts
        )
        summary_text = (
            f"Concentration risk detected: {len(alerts)} asset(s) exceed the "
            f"{threshold}% threshold ({top})."
        )
    else:
        summary_text = (
            f"Portfolio within concentration limits: all {len(portfolio.holdings)} "
            f"asset(s) are at or below {threshold}%."
        )

    report = ConcentrationRiskReport(
        risk_detected=bool(alerts),
        max_weight_pct=threshold,
        total_value_eur=portfolio.total_value_eur.quantize(TWO_PLACES, rounding=ROUND_HALF_UP),
        breach_count=len(alerts),
        flagged_assets=alerts,
        summary=summary_text,
    )
    return report.model_dump(mode="json")


def main() -> None:
    """Run the AssetPulse MCP server (stdio by default, or streamable-http/sse in Docker)."""
    transport = os.getenv("MCP_TRANSPORT", "stdio")
    if transport == "stdio":
        mcp.run(transport="stdio")
    else:
        host = os.getenv("MCP_HOST", "0.0.0.0")
        port = int(os.getenv("MCP_PORT", "8000"))
        mcp.run(transport=transport, host=host, port=port)  # type: ignore[arg-type]


if __name__ == "__main__":
    main()
