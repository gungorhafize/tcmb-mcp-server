# TCMB MCP Server

[![CI](https://github.com/gungorhafize/tcmb-mcp-server/actions/workflows/ci.yml/badge.svg)](https://github.com/gungorhafize/tcmb-mcp-server/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-17%2B-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-brightgreen)
![MCP](https://img.shields.io/badge/MCP-stdio-blue)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

A [Model Context Protocol](https://modelcontextprotocol.io) server that gives AI assistants
such as Claude the official exchange rates of the **Central Bank of the Republic of Türkiye (TCMB)**.

Built with **Java 17**, **Spring Boot 4** and **Spring AI's MCP server**.

> "How much was 1,000 euros in lira last Friday?"
> "How has the dollar moved since the start of December?"
>
> The assistant answers these from TCMB's own published bulletins, not from memory.

## Tools

| Tool | What it does |
|---|---|
| `get_exchange_rates` | Every currency in one day's bulletin |
| `get_exchange_rate` | One currency: forex and banknote, buying and selling |
| `convert_currency` | Converts between any two currencies, TRY included; other pairs cross through TRY |
| `get_rate_history` | Daily rates over a range (max 92 days) with first, last, min, max and % change |

Every tool takes an optional date (`yyyy-MM-dd` or `dd.MM.yyyy`). On a weekend or public holiday
the previous business day's bulletin is used, and the response says which bulletin that was.
Every tool is marked read-only for the client.

### Example

`convert_currency {"amount": 100, "from": "USD", "to": "EUR", "date": "2026-12-20"}` (a Sunday):

```json
{
  "amount": 100, "from": "USD", "to": "EUR",
  "result": 93.2618, "rate": 0.932618,
  "rateType": "FOREX_BUYING",
  "bulletinDate": "2026-12-18", "bulletinNo": "2026/239"
}
```

## Getting started

Requirements: Java 17 or newer. Maven isn't needed, because the wrapper downloads it.

```bash
git clone https://github.com/gungorhafize/tcmb-mcp-server.git
cd tcmb-mcp-server
./mvnw package
```

This builds `target/tcmb-mcp-server.jar`.

### Claude Desktop

Add the server to `claude_desktop_config.json` and restart Claude Desktop:

```json
{
  "mcpServers": {
    "tcmb": {
      "command": "java",
      "args": ["-jar", "/absolute/path/to/tcmb-mcp-server.jar"]
    }
  }
}
```

### Claude Code

```bash
claude mcp add tcmb -- java -jar /absolute/path/to/tcmb-mcp-server.jar
```

### Docker

```bash
docker build -t tcmb-mcp-server .
```

Use `"command": "docker", "args": ["run", "-i", "--rm", "tcmb-mcp-server"]` in the client config.
The `-i` flag is required because MCP talks over stdin/stdout.

## Design notes

- **Weekends and holidays:** TCMB publishes nothing on those days and answers 404. The service walks back
  to the closest earlier bulletin, up to 10 days. Saturdays and Sundays are skipped without an HTTP request.
- **Caching:** A published bulletin never changes, so past days are cached for the life of the process.
  The latest bulletin is cached for 10 minutes. A missing bulletin for *today* is not cached, because
  TCMB publishes it in the afternoon.
- **Money uses `BigDecimal`** throughout, with explicit rounding. Prices respect TCMB's `Unit`
  (JPY, for example, is quoted per 100).
- **Safe XML parsing:** DOCTYPE declarations and external entities are rejected (XXE protection).
- **Resilience:** HTTP connect and read timeouts, plus one retry on network errors.
- **Clean stdio:** No banner and no console logging, since anything else on stdout would break the
  protocol. Logs go to `${java.io.tmpdir}/tcmb-mcp-server.log`.
- **Helpful errors:** An unknown currency lists the available codes. A future date, a reversed range
  or an unpublished rate type each get a plain explanation the assistant can relay.

## Project layout

```
src/main/java/dev/tcmbmcp
├── client/    HTTP client for TCMB and the hardened XML parser
├── model/     Bulletin, currency rate and rate type
├── service/   Lookup, weekend fallback, caching, conversion and history
└── tool/      The MCP tools (@McpTool)
```

## Tests

```bash
./mvnw verify
```

30 tests cover:
- parsing a real TCMB bulletin, including the XXE case
- the HTTP client, against a local server that imitates TCMB (404, 500, timeout and retry)
- weekend and holiday fallback, caching, cross rates, `Unit` handling and history summaries, using a
  fake client and a controllable clock

CI runs them on Java 17 and 21.

## Configuration

Every setting can be overridden as a property or environment variable (e.g. `TCMB_READ_TIMEOUT=20s`):

| Property | Default |
|---|---|
| `tcmb.base-url` | `https://www.tcmb.gov.tr/kurlar` |
| `tcmb.connect-timeout` / `tcmb.read-timeout` | `5s` / `10s` |
| `tcmb.latest-cache-ttl` | `10m` |
| `tcmb.max-lookback-days` | `10` |
| `tcmb.max-history-days` | `92` |

## Türkçe özet

TCMB'nin resmî döviz kurlarını Claude gibi yapay zekâ asistanlarına sunan bir MCP sunucusu.
Asistan "Geçen cuma 1.000 euro kaç TL'ydi?" ya da "Dolar aralık başından beri ne kadar değişti?"
gibi soruları TCMB'nin yayımladığı bültenlerden cevaplar. Hafta sonu ve resmî tatillerde bir önceki
iş gününün bülteni kullanılır.

## Disclaimer

Not affiliated with TCMB. The data comes from TCMB's public rate files and is for information
only. For legal and financial use, check TCMB's website.

## License

[MIT](LICENSE)
