"""Minimal MCP stdio client calling get_portfolio_summary and check_concentration_risk."""

import asyncio
import os
from pathlib import Path
from mcp import ClientSession, StdioServerParameters
from mcp.client.stdio import stdio_client

SERVER_BIN = str(Path(__file__).resolve().parent / ".venv" / "bin" / "assetpulse-mcp")


async def main() -> None:
    params = StdioServerParameters(
        command=SERVER_BIN,
        env={**os.environ, "ASSET_SERVICE_URL": os.getenv("ASSET_SERVICE_URL", "http://localhost:8080")},
    )
    async with stdio_client(params) as (read, write), ClientSession(read, write) as session:
        await session.initialize()
        for name, args in [("get_portfolio_summary", {}), ("check_concentration_risk", {"max_weight_pct": 40.0})]:
            res = await session.call_tool(name, args)
            print(f"\n=== {name} ===\n{res.content[0].text}")


if __name__ == "__main__":
    asyncio.run(main())
