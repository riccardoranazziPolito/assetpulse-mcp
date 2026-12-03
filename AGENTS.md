# Project Rules — AssetPulse
- Keep code clean, idiomatic, and minimal (no unnecessary abstractions, no Lombok magic if plain Java 21 records suffice).
- Use `BigDecimal` (never `double`/`float`) for all prices, quantities, and P&L calculations.
- Never expose JPA `@Entity` classes in REST controllers; always map to Java `record` DTOs.
- Always run tests (`mvn test` / `pytest`) after modifying code and fix any failure before concluding.
- Keep `README.md` concise and recruiter-ready.