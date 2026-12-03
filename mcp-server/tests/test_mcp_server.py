"""Unit tests for the AssetPulse FastMCP server and typed HTTP client."""

from __future__ import annotations

from collections.abc import Generator
import httpx
import pytest

from assetpulse_mcp.client import AssetServiceClient
from assetpulse_mcp.server import (
    check_concentration_risk,
    get_asset_quote,
    get_portfolio_summary,
    mcp,
    set_client_override,
)


@pytest.fixture(autouse=True)
def reset_client_override() -> Generator[None, None, None]:
    yield
    set_client_override(None)


def _inject_mock_handler(handler) -> None:
    transport = httpx.MockTransport(handler)
    client = AssetServiceClient(
        base_url="http://test-backend:8080",
        timeout_seconds=2.0,
        transport=transport,
    )
    set_client_override(client)


async def test_fastmcp_registers_three_typed_tools() -> None:
    tools = await mcp.list_tools()
    tool_names = {tool.name for tool in tools}
    assert tool_names == {
        "get_asset_quote",
        "get_portfolio_summary",
        "check_concentration_risk",
    }

    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            200,
            json={
                "symbol": "ETH",
                "name": "Ethereum",
                "priceEur": 3150.25,
                "source": "coingecko",
                "updatedAt": "2026-12-03T14:00:00Z",
            },
        )

    _inject_mock_handler(handler)
    call_result = await mcp.call_tool("get_asset_quote", {"symbol": "eth"})
    assert call_result is not None


async def test_valid_quote_and_portfolio_summary() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        if request.url.path == "/api/v1/assets/BTC":
            return httpx.Response(
                200,
                json={
                    "symbol": "BTC",
                    "name": "Bitcoin",
                    "priceEur": 85000.00,
                    "source": "coingecko",
                    "updatedAt": "2026-12-03T14:00:00Z",
                },
            )
        if request.url.path == "/api/v1/portfolio/summary":
            return httpx.Response(
                200,
                json={
                    "totalValueEur": 25000.00,
                    "totalCostBasisEur": 20500.00,
                    "unrealizedPnlEur": 4500.00,
                    "unrealizedPnlPct": 21.95,
                    "holdings": [
                        {
                            "symbol": "BTC",
                            "name": "Bitcoin",
                            "quantity": 0.20,
                            "avgBuyPriceEur": 65000.00,
                            "currentPriceEur": 85000.00,
                            "marketValueEur": 17000.00,
                            "unrealizedPnlEur": 4000.00,
                            "unrealizedPnlPct": 30.77,
                            "allocationPct": 68.00,
                        },
                        {
                            "symbol": "ETH",
                            "name": "Ethereum",
                            "quantity": 2.50,
                            "avgBuyPriceEur": 3000.00,
                            "currentPriceEur": 3200.00,
                            "marketValueEur": 8000.00,
                            "unrealizedPnlEur": 500.00,
                            "unrealizedPnlPct": 6.67,
                            "allocationPct": 32.00,
                        },
                    ],
                },
            )
        return httpx.Response(404)

    _inject_mock_handler(handler)

    quote = await get_asset_quote(" btc ")
    assert quote["symbol"] == "BTC"
    assert quote["price_eur"] == "85000.0" or quote["price_eur"] == "85000"
    assert quote["source"] == "coingecko"

    summary = await get_portfolio_summary()
    assert summary["total_value_eur"] in ("25000.0", "25000")
    assert summary["unrealized_pnl_pct"] == "21.95"
    assert len(summary["holdings"]) == 2
    assert summary["holdings"][0]["symbol"] == "BTC"


async def test_concentration_risk_alert_triggered_and_within_limits() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            200,
            content=(
                b'{"totalValueEur":100000.00,"totalCostBasisEur":80000.00,'
                b'"unrealizedPnlEur":20000.00,"unrealizedPnlPct":25.00,'
                b'"holdings":['
                b'{"symbol":"BTC","name":"Bitcoin","quantity":0.85,"avgBuyPriceEur":65000.00,'
                b'"currentPriceEur":85294.12,"marketValueEur":72500.00,'
                b'"unrealizedPnlEur":17250.00,"unrealizedPnlPct":31.22,"allocationPct":72.50},'
                b'{"symbol":"SOL","name":"Solana","quantity":137.50,"avgBuyPriceEur":180.00,'
                b'"currentPriceEur":200.00,"marketValueEur":27500.00,'
                b'"unrealizedPnlEur":2750.00,"unrealizedPnlPct":11.11,"allocationPct":27.50}'
                b"]}"
            ),
            headers={"Content-Type": "application/json"},
        )

    _inject_mock_handler(handler)

    alert_report = await check_concentration_risk(max_weight_pct=40.0)
    assert alert_report["risk_detected"] is True
    assert alert_report["breach_count"] == 1
    assert alert_report["max_weight_pct"] == "40.00"
    assert len(alert_report["flagged_assets"]) == 1
    flagged = alert_report["flagged_assets"][0]
    assert flagged["symbol"] == "BTC"
    assert flagged["allocation_pct"] == "72.50"
    assert flagged["excess_weight_pct"] == "32.50"
    assert "BTC at 72.50%" in alert_report["summary"]

    safe_report = await check_concentration_risk(max_weight_pct=80.0)
    assert safe_report["risk_detected"] is False
    assert safe_report["breach_count"] == 0
    assert safe_report["flagged_assets"] == []


async def test_pydantic_validation_failure_rejects_untrusted_payload() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        if request.url.path == "/api/v1/assets/BTC":
            # Negative price and unexpected extra field must both fail strict validation
            return httpx.Response(
                200,
                json={
                    "symbol": "BTC",
                    "name": "Bitcoin",
                    "priceEur": -100.00,
                    "source": "coingecko",
                    "updatedAt": "2026-12-03T14:00:00Z",
                    "untrustedExtra": "unexpected",
                },
            )
        return httpx.Response(
            200,
            json={"totalValueEur": "not-a-decimal", "holdings": []},
        )

    _inject_mock_handler(handler)

    quote_err = await get_asset_quote("BTC")
    assert quote_err["ok"] is False
    assert quote_err["error_code"] == "RESPONSE_VALIDATION_ERROR"

    summary_err = await get_portfolio_summary()
    assert summary_err["ok"] is False
    assert summary_err["error_code"] == "RESPONSE_VALIDATION_ERROR"


async def test_backend_unreachable_and_timeout_handled_gracefully() -> None:
    def unreachable_handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("Connection refused", request=request)

    _inject_mock_handler(unreachable_handler)
    unreachable_res = await get_portfolio_summary()
    assert unreachable_res["ok"] is False
    assert unreachable_res["error_code"] == "BACKEND_UNREACHABLE"
    assert "Connection refused" in unreachable_res["message"]

    def timeout_handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ReadTimeout("Read timed out", request=request)

    _inject_mock_handler(timeout_handler)
    timeout_res = await check_concentration_risk(max_weight_pct=35.0)
    assert timeout_res["ok"] is False
    assert timeout_res["error_code"] == "BACKEND_TIMEOUT"


async def test_asset_not_found_and_env_url_configuration(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("ASSET_SERVICE_URL", "http://custom-host:9090/")
    env_client = AssetServiceClient()
    assert env_client.base_url == "http://custom-host:9090"

    def not_found_handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            404,
            json={
                "timestamp": "2026-12-03T14:00:00Z",
                "status": 404,
                "error": "Not Found",
                "message": "Unknown or unsupported asset symbol: DOGE999",
                "path": "/api/v1/assets/DOGE999",
            },
        )

    _inject_mock_handler(not_found_handler)
    not_found = await get_asset_quote("DOGE999")
    assert not_found == {
        "ok": False,
        "error_code": "ASSET_NOT_FOUND",
        "message": "Unknown or unsupported asset symbol: DOGE999",
        "status_code": 404,
    }

    bad_threshold = await check_concentration_risk(max_weight_pct=-10.0)
    assert bad_threshold["ok"] is False
    assert bad_threshold["error_code"] == "INVALID_INPUT"
