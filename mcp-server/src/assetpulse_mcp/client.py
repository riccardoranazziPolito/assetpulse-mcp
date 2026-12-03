"""Async HTTP client for communicating with /asset-service."""

from __future__ import annotations

import json
import os
from urllib.parse import quote

import httpx
from pydantic import ValidationError

from assetpulse_mcp.models import AssetQuote, ErrorCode, PortfolioSummary, ToolErrorResponse

DEFAULT_ASSET_SERVICE_URL = "http://localhost:8080"
DEFAULT_TIMEOUT_SECONDS = 5.0


class AssetServiceClientError(Exception):
    """Structured client error raised on transport, HTTP status, or schema validation failures."""

    def __init__(
        self,
        error_code: ErrorCode,
        message: str,
        status_code: int | None = None,
    ) -> None:
        super().__init__(message)
        self.error_code: ErrorCode = error_code
        self.message = message
        self.status_code = status_code

    def to_error_response(self) -> ToolErrorResponse:
        return ToolErrorResponse(
            error_code=self.error_code,
            message=self.message,
            status_code=self.status_code,
        )


class AssetServiceClient:
    """Typed async client that validates all /asset-service responses with Pydantic v2."""

    def __init__(
        self,
        base_url: str | None = None,
        timeout_seconds: float | None = None,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        resolved_url = base_url or os.getenv("ASSET_SERVICE_URL", DEFAULT_ASSET_SERVICE_URL)
        self.base_url = resolved_url.rstrip("/")
        self.timeout_seconds = (
            timeout_seconds
            if timeout_seconds is not None
            else float(os.getenv("ASSET_SERVICE_TIMEOUT_SECONDS", str(DEFAULT_TIMEOUT_SECONDS)))
        )
        self._transport = transport

    async def get_asset_quote(self, symbol: str) -> AssetQuote:
        cleaned = symbol.strip().upper() if symbol else ""
        if not cleaned:
            raise AssetServiceClientError(
                error_code="INVALID_INPUT",
                message="Asset symbol must not be blank.",
            )

        encoded_symbol = quote(cleaned, safe="")
        raw = await self._get_bytes(f"/api/v1/assets/{encoded_symbol}")
        try:
            return AssetQuote.model_validate_json(raw)
        except ValidationError as exc:
            raise AssetServiceClientError(
                error_code="RESPONSE_VALIDATION_ERROR",
                message=f"Asset quote response failed schema validation ({exc.error_count()} error(s)).",
            ) from exc

    async def get_portfolio_summary(self) -> PortfolioSummary:
        raw = await self._get_bytes("/api/v1/portfolio/summary")
        try:
            return PortfolioSummary.model_validate_json(raw)
        except ValidationError as exc:
            raise AssetServiceClientError(
                error_code="RESPONSE_VALIDATION_ERROR",
                message=f"Portfolio summary response failed schema validation ({exc.error_count()} error(s)).",
            ) from exc

    async def _get_bytes(self, path: str) -> bytes:
        try:
            async with httpx.AsyncClient(
                base_url=self.base_url,
                timeout=self.timeout_seconds,
                transport=self._transport,
            ) as client:
                response = await client.get(path, headers={"Accept": "application/json"})
        except httpx.TimeoutException as exc:
            raise AssetServiceClientError(
                error_code="BACKEND_TIMEOUT",
                message=f"Request to asset-service timed out after {self.timeout_seconds}s ({path}).",
            ) from exc
        except httpx.RequestError as exc:
            raise AssetServiceClientError(
                error_code="BACKEND_UNREACHABLE",
                message=f"Unable to connect to asset-service at {self.base_url}: {exc}",
            ) from exc

        if response.status_code >= 400:
            detail = _extract_error_message(response)
            if response.status_code == 404:
                raise AssetServiceClientError(
                    error_code="ASSET_NOT_FOUND",
                    message=detail,
                    status_code=404,
                )
            raise AssetServiceClientError(
                error_code="BACKEND_HTTP_ERROR",
                message=detail,
                status_code=response.status_code,
            )

        return response.content


def _extract_error_message(response: httpx.Response) -> str:
    try:
        payload = json.loads(response.content)
        if isinstance(payload, dict) and isinstance(payload.get("message"), str) and payload["message"]:
            return payload["message"]
    except (ValueError, TypeError):
        pass
    return f"asset-service returned HTTP {response.status_code}."
