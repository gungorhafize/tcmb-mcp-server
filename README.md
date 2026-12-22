# TCMB MCP Server

[![CI](https://github.com/gungorhafize/tcmb-mcp-server/actions/workflows/ci.yml/badge.svg)](https://github.com/gungorhafize/tcmb-mcp-server/actions/workflows/ci.yml)
![Java](https://img.shields.io/badge/Java-17%2B-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-brightgreen)
![MCP](https://img.shields.io/badge/MCP-stdio-blue)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

A [Model Context Protocol](https://modelcontextprotocol.io) server that gives AI assistants
such as Claude the official exchange rates of the **Central Bank of the Republic of Türkiye (TCMB)**,
plus Turkish inflation and any other series from TCMB's statistics service **EVDS**.

Built with **Java 17**, **Spring Boot 4** and **Spring AI's MCP server**.

> "How much was 1,000 euros in lira last Friday?"
> "How has the dollar moved since the start of December?"
> "What is 1,000 lira from January 2020 worth in today's prices?"
>
> The assistant answers these from TCMB's own published data, not from memory.

## Tools

| Tool | What it does |
|---|---|
| `get_exchange_rates` | Every currency in one day's bulletin |
| `get_exchange_rate` | One currency: forex and banknote, buying and selling |
| `convert_currency` | Converts between any two currencies, TRY included; other pairs cross through TRY |
| `get_rate_history` | Daily rates over a range (max 92 days) with first, last, min, max and % change |

Every exchange rate tool takes an optional date (`yyyy-MM-dd` or `dd.MM.yyyy`). On a weekend or public
holiday the previous business day's bulletin is used, and the response says which bulletin that was.

### Inflation and EVDS

| Tool | What it does | Key needed? |
|---|---|---|
| `get_inflation` | Consumer price index (TÜFE) per month with monthly and annual change, plus the change over the range. Defaults to the latest 12 months | No |
| `inflation_adjusted_value` | What an amount of lira from one month is worth in another month's prices, with cumulative and average annual inflation | No |
| `get_evds_series` | Any EVDS series by code, optionally with an EVDS formula (e.g. `ANNUAL_PERCENT_CHANGE`) and frequency conversion | Yes |

Where the inflation numbers come from:

| Situation | Source | Shown in the answer |
|---|---|---|
| No `EVDS_API_KEY` | TCMB's public consumer prices page | `source` names the page |
| Key set | EVDS CPI index (exact) | `source` names the EVDS series |
| Key set, but EVDS fails (wrong key, outage) | TCMB's public consumer prices page | `note` says why EVDS was skipped |

Results checked against live data on 2026-12-22, with no key:

| Question | Answer |
|---|---|
| Inflation in November 2026 | 30.08% annual, 1.11% monthly (the published TURKSTAT figures) |
| Inflation in 2025 (`startMonth` 2025-01, `endMonth` 2025-12) | 30.90% |
| 1,000 TL from January 2020 in November 2026 prices | 10,144 TL (914% cumulative, 40.36% a year on average) |
| A month that is not published yet | Error naming the latest published month (2026-11) |
| `get_evds_series` with no key | Error explaining how to get a free key |

`inflation_adjusted_value {"amount": 1000, "fromMonth": "2020-01"}`, with no key:

```json
{
  "amount": 1000, "fromMonth": "2020-01", "toMonth": "2026-11",
  "adjustedAmount": 10144.00, "factor": 10.143998,
  "cumulativeInflationPercent": 914.40, "averageAnnualInflationPercent": 40.36, "months": 82,
  "source": "TCMB consumer prices page (...)", "note": null
}
```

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

### EVDS API key

Every tool except `get_evds_series` works without a key. With a key, the inflation tools also read
the exact CPI index from EVDS instead of rebuilding it from published rates. To get a free key:

1. Go to [evds3.tcmb.gov.tr](https://evds3.tcmb.gov.tr), TCMB's statistics site (EVDS, *Elektronik Veri
   Dağıtım Sistemi*).
2. Sign up (*Üye Ol*) and confirm your account with the link EVDS emails you.
3. Log in, click your user name at the top right and open **Profile** (*Profil*).
4. At the bottom of the page click **Copy API Key**. The key is a long string of letters and digits.
5. Pass it to the server as the `EVDS_API_KEY` environment variable (see the client configs below).

TCMB's own guide to the web service, with the same steps and every parameter, is the
[EVDS Web Service Guide](https://evds3.tcmb.gov.tr/igmevdsms-dis/documents/showDocument?docId=16) (PDF).

Keep the key private: put it in your client config or environment, never in the repository. The server
reads it only from the environment, sends it to EVDS in an HTTP header as EVDS requires, and never
writes it to a URL or a log.

### Claude Desktop

Add the server to `claude_desktop_config.json` and restart Claude Desktop:

```json
{
  "mcpServers": {
    "tcmb": {
      "command": "java",
      "args": ["-jar", "/absolute/path/to/tcmb-mcp-server.jar"],
      "env": { "EVDS_API_KEY": "your-evds-api-key" }
    }
  }
}
```

### Claude Code

```bash
claude mcp add tcmb -e EVDS_API_KEY=your-evds-api-key -- java -jar /absolute/path/to/tcmb-mcp-server.jar
```

### Docker

```bash
docker build -t tcmb-mcp-server .
```

Use `"command": "docker", "args": ["run", "-i", "--rm", "-e", "EVDS_API_KEY", "tcmb-mcp-server"]` in the
client config, with `EVDS_API_KEY` set in its `env`.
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
- **Two CPI sources, with fallback:** With an EVDS key the inflation tools read the CPI index from EVDS.
  Without one, or when EVDS fails, they read TCMB's public
  [consumer prices page](https://www.tcmb.gov.tr/wps/wcm/connect/TR/TCMB+TR/Main+Menu/Istatistikler/Enflasyon+Verileri/Tuketici+Fiyatlari),
  which lists the official annual and monthly change for every month since 2005. Those published rates
  are returned as they are; the index for multi-month questions is rebuilt by compounding the monthly
  rates. They are rounded to two decimals, so the rebuilt index drifts slightly: the 12 months to
  November 2026 compound to 30.07% against the published 30.08%. Every answer names its `source`, and a
  `note` explains when the preferred source failed (e.g. a wrong key).
- **Inflation across the CPI rebase:** TURKSTAT moved the consumer price index to a 2025=100 base and
  archived the 2003=100 series. The server downloads both and chains them: the newest series is kept
  as it is, and months only the old one has are rescaled at a month both share. Rates are ratios
  between months, so the base does not change them. Monthly and annual changes are computed from the
  index itself, so one download (cached for 6 hours) answers every inflation question.
- **EVDS quirks handled:** parameters go in the URL path without `?`, dates are `dd-MM-yyyy`, the key goes
  in a header, values arrive as strings, monthly periods look like `2025-3`, and a formula renames the
  value's column. Series codes are checked before they reach a URL.
- **Helpful errors:** An unknown currency lists the available codes. A future date, a reversed range
  or an unpublished rate type each get a plain explanation the assistant can relay.

## Project layout

```
src/main/java/dev/tcmbmcp
├── client/    HTTP client for TCMB and the hardened XML parser
├── model/     Bulletin, currency rate and rate type
├── service/   Lookup, weekend fallback, caching, conversion and history
├── evds/      EVDS client, JSON parser, formulas and frequencies
├── inflation/ CPI sources (EVDS, TCMB page) with fallback, inflation rates and adjusted values
└── tool/      The MCP tools (@McpTool)
```

## Tests

```bash
./mvnw verify
```

65 tests cover:
- parsing a real TCMB bulletin, including the XXE case
- the HTTP clients, against local servers that imitate TCMB and EVDS (404, 500, timeout and retry,
  a refused key, an HTML answer, the exact EVDS URL and key header)
- EVDS JSON in the shape the service sends, formula columns and every period label form
- weekend and holiday fallback, caching, cross rates, `Unit` handling and history summaries
- CPI chaining across the rebase, monthly and annual inflation, and inflation-adjusted values,
  using fake clients and a controllable clock
- reading TCMB's consumer prices page, rebuilding its index, and falling back between sources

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
| `cpi-page.url` | TCMB's consumer prices page |
| `evds.api-key` | `EVDS_API_KEY` environment variable |
| `evds.base-url` | `https://evds3.tcmb.gov.tr/igmevdsms-dis` |
| `evds.read-timeout` | `30s` |
| `evds.cache-ttl` | `6h` |
| `evds.cpi-series` | `TP.TUKFIY2025.GENEL, TP.FG.J0` (newest base first) |
| `evds.max-inflation-months` | `120` |

## Türkçe özet

TCMB'nin resmî döviz kurlarını Claude gibi yapay zekâ asistanlarına sunan bir MCP sunucusu.
Asistan "Geçen cuma 1.000 euro kaç TL'ydi?" ya da "Dolar aralık başından beri ne kadar değişti?"
gibi soruları TCMB'nin yayımladığı bültenlerden cevaplar. Hafta sonu ve resmî tatillerde bir önceki
iş gününün bülteni kullanılır.

Enflasyon araçları kurulum gerektirmez: aylık ve yıllık TÜFE değişimi ile "2020 Ocak'taki 1.000 TL
bugün kaç TL eder?" gibi soruları TCMB'nin Tüketici Fiyatları sayfasından cevaplar. Ücretsiz EVDS
anahtarı verilirse endeks doğrudan EVDS'den okunur ve EVDS'deki herhangi bir seri de çekilebilir.

**EVDS anahtarı nasıl alınır?**
1. [evds3.tcmb.gov.tr](https://evds3.tcmb.gov.tr) adresine gidin.
2. **Üye Ol** ile kayıt olun ve e-postanıza gelen bağlantıyla hesabınızı onaylayın.
3. Giriş yapın, sağ üstte kullanıcı adınıza tıklayıp **Profil** sayfasını açın.
4. Sayfanın altındaki **Copy API Key** düğmesine basın.
5. Anahtarı Claude Desktop ayarındaki `env` bölümüne `EVDS_API_KEY` olarak yazın.

Anahtar size özeldir; GitHub'a yüklemeyin, kimseyle paylaşmayın.

| Durum | Enflasyon verisi nereden gelir? |
|---|---|
| Anahtar yok | TCMB'nin herkese açık Tüketici Fiyatları sayfası |
| Anahtar var | EVDS (daha hassas endeks) |
| Anahtar var ama EVDS hata veriyor | Sayfa; cevaptaki `note` alanı nedenini açıklar |

22 Aralık 2026'da anahtarsız denenen örnekler:
- Kasım 2026 enflasyonu: yıllık %30,08, aylık %1,11 (TÜİK'in açıkladığı rakamlar)
- 2025 yılı enflasyonu: %30,90
- Ocak 2020'deki 1.000 TL, Kasım 2026 fiyatlarıyla 10.144 TL eder (toplam %914, yıllık ortalama %40,36)

Sınırlamalar:
- `get_evds_series` için EVDS anahtarı gerekir.
- Anahtarsız kullanımda sayfadaki oranlar iki ondalıklı yuvarlanmış olduğundan çok aylık hesaplarda
  binde birlik sapma olabilir (12 aylık hesap %30,07, resmi rakam %30,08).
- TCMB sayfanın yapısını değiştirirse araç bunu açık bir hatayla bildirir; EVDS anahtarı varsa sayfa
  hiç kullanılmaz.
- Sayfa Ocak 2005'ten başlar, EVDS ise Ocak 2003'ten.

## Limitations

- `get_evds_series` needs an EVDS key. There is no key-free way to read an arbitrary EVDS series.
- Without a key, multi-month inflation is rebuilt from rates rounded to two decimals. Over a year the
  result can differ from TURKSTAT's index by about 0.01 percentage points (30.07% against 30.08% for the
  12 months to November 2026). Single-month annual and monthly rates are the published ones, unchanged.
- The key-free source reads an HTML page. If TCMB changes the page's layout, the inflation tools answer
  with an error saying so until the parser is updated. Setting an EVDS key avoids the page entirely.
- The page starts in January 2005; EVDS goes back to January 2003.
- There is no dedicated policy-rate tool yet. Any EVDS series, including interest rates, can be read
  with `get_evds_series` if you know its code.

## Disclaimer

Not affiliated with TCMB or TURKSTAT. The data comes from TCMB's public rate files and EVDS and is
for information only. For legal and financial use, check TCMB's website.

## License

[MIT](LICENSE)
