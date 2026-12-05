# emi-ingest

Loads New Zealand wholesale electricity data from the Electricity Authority's EMI website into Postgres. It is the data foundation for the [NZ Power Market Analyst](../../docs/nz-power-market-analyst.md) project: everything later (MCP server, agent, evals) queries the tables this fills.

## Goal

Download EMI's monthly **final energy prices** and **metered generation** CSVs for a date window, and load them into Postgres so that they are correct to the cent, safe to re-run, and quick to query.

## What I'm learning

- Spring Batch 6 on Spring Boot 4: jobs, steps, the JDBC job repository, launching jobs from a REST API
- Documenting an API with OpenAPI (springdoc) and Swagger UI
- Bulk loading with Postgres `COPY`, then idempotent upserts (`INSERT … ON CONFLICT`)
- Range partitioning by month, and Flyway-managed schemas
- Time in energy markets: trading periods and daylight saving
- Change detection with HTTP `ETag`s, and testing against real Postgres with Testcontainers

## Stack

Java 25 · Spring Boot 4.2 · Spring Batch 6.1 · Spring MVC + springdoc OpenAPI · Flyway · PostgreSQL 17 (docker-compose) · Apache Commons CSV · JUnit 5 + Testcontainers

## Run it

Needs Java 25 and Docker Desktop. Maven comes with the wrapper.

The app always runs with the **repo root** as its working directory, because that is where `compose.yaml`, `.env` and `data/` live. The IntelliJ run configuration and the Maven plugin both set this for you.

**One-time setup** (from the repo root):

```powershell
copy .env.example .env         # then set POSTGRES_PASSWORD (and EMI_FROM / EMI_TO if you like)
```

It runs in one of two modes:

| Mode | IntelliJ run configuration | What it does |
|---|---|---|
| **API** (default) | **EmiIngestApplication** | Starts Postgres, migrates, and serves a REST API with Swagger UI at **http://localhost:8080/swagger-ui.html**. Keeps running. Loads start from the API. |
| **Batch** | **EmiIngestApplication (batch)** | Loads `EMI_FROM`..`EMI_TO` once and exits (code 0 = completed). This is how a scheduler runs it. |

**IntelliJ:** open the repo root folder, let it import the Maven project in `services/emi-ingest`, then pick a run configuration from the drop-down (they come from `.run/` in the repo).

**Command line** (PowerShell; on macOS/Linux use `./mvnw`):

```powershell
cd services\emi-ingest
.\mvnw.cmd spring-boot:run                                         # API mode
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=batch"      # batch mode: load once, exit
.\mvnw.cmd test                                                    # unit + Testcontainers tests (needs Docker running)
```

## API

Open **http://localhost:8080/swagger-ui.html** to try every endpoint. The OpenAPI document is at `/v3/api-docs`.

| Method | Path | What it does |
|---|---|---|
| `POST` | `/api/ingest?from=&to=` | Start a load in the background (defaults to `EMI_FROM`..`EMI_TO`). 202 when started, 409 if one is already running. |
| `GET` | `/api/ingest/status` | Whether a load is running, and the default window |
| `GET` | `/api/ingest/runs?limit=` | Recent file loads from `ops.ingest_run`: status, rows, errors |
| `GET` | `/api/nodes` | Grid nodes with prices loaded, and the dates covered |
| `GET` | `/api/prices?node=&from=&to=` | Half-hourly final prices at one node (max 31 days) |
| `GET` | `/api/prices/daily?node=&from=&to=` | Daily average, min and max price at one node (max 366 days) |
| `GET` | `/api/generation/daily-mix?from=&to=` | Generation per day by fuel, in MWh (max 366 days) |
| `GET` | `/api/generation/plants?from=&to=&limit=` | Biggest generators over the window, in MWh |

Try: load the default week with `POST /api/ingest`, watch `GET /api/ingest/runs` until both files show `SUCCESS`, then `GET /api/prices/daily?node=HAY2201&from=2026-09-24&to=2026-09-30` (Haywards, Wellington).

The API is for local use: it has no authentication, so don't expose port 8080 beyond your machine.

## Data

The window defaults to **24–30 Sep 2026**, a week that includes the day daylight saving started. Change it with `EMI_FROM` and `EMI_TO` (inclusive NZ trading dates) in `.env` or the environment, or pass `from` / `to` to the API. Postgres stays running after the app stops, on `localhost:5432`:

```bash
# from the repo root
docker compose exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

```sql
-- Average daily price at Haywards (Wellington)
select trading_date, round(avg(price_nzd_mwh), 2) as avg_nzd_mwh
from market.final_price
where node_code = 'HAY2201'
group by trading_date
order by trading_date;
```

## How it works

```
emiIngestJob
 ├─ loadFinalPrices   (YYYYMM_FinalEnergyPrices.csv → market.final_price)
 └─ loadGeneration    (YYYYMM_Generation_MD.csv     → market.generation)

for each month in the window:
  HEAD file on EMI ──► 404? warn "not published yet", skip
        │
        ▼
  same ETag as the last SUCCESS in ops.ingest_run, and that run covered these dates? ──► skip
        │
        ▼
  download (to <repo root>/data/raw, via a .part file, size checked)
        │
        ▼
  one transaction: create month partition → temp table → COPY → upsert → commit
        │
        ▼
  ops.ingest_run: SUCCESS with rows read / changed (or FAILED with the error)
```

| Table | Grain | Key |
|---|---|---|
| `market.final_price` | node × trading period | `node_code, trading_date, trading_period` |
| `market.generation` | plant connection × trading period (unpivoted from TP1..TP50) | `poc_code, nwk_code, gen_code, trading_date, trading_period` |
| `ops.ingest_run` | one attempt to load one file | `id` |
| `batch.batch_*` | Spring Batch job and step history | |

Both fact tables are partitioned by month on `trading_date` and carry `source_file`, so every number can be traced to an EMI file.

## Design notes

- **Trading periods and daylight saving.** A trading day has 48 half-hour periods, but 46 on the day daylight saving starts and 50 on the day it ends. `period_start_utc` is computed as local midnight plus `(period − 1) × 30 min` of *elapsed* time, which is right on all three. On 27 Sep 2026, period 4 starts at 01:30 NZST and period 5 at 03:00 NZDT, 30 minutes later.
- **Idempotent by design.** A file is skipped when its ETag and date window were already loaded. When it is loaded, rows are upserted and only rows whose values differ are written, so re-loading identical data reports 0 changed rows, and a republished correction updates in place.
- **One transaction per file.** A failure rolls the whole file back, so a month is never half-loaded. The `ops.ingest_run` row is written outside that transaction, so failures are still recorded.
- **Fail loudly on layout changes.** Columns are read by header name. A missing column stops the job with a clear message rather than loading shifted data.
- **Raw codes kept.** EMI's `Fuel_Code` values are inconsistent (`Hydro` and `HYD`, `Geo` and `GEO`, `Wind` and `WIN`, `ELE` for batteries). They are stored as published; normalising them belongs in a later `ref.plant` table.
- **Spring Batch with tasklets.** The load is set-based (`COPY` plus one upsert per file), so each step is a tasklet, not a row-by-row chunk step. Spring Batch still gives a recorded history of every run in the `batch` schema.

## Troubleshooting

**`PKIX path building failed` from Maven or the app.** Antivirus that scans HTTPS (for example Norton Web/Mail Shield) re-signs certificates with its own root, which Windows trusts but Java does not. Tell Java to use the Windows certificate store:

```powershell
$env:JAVA_TOOL_OPTIONS = "-Djavax.net.ssl.trustStoreType=Windows-ROOT"
```

## Data source and licence

Data: www.emi.ea.govt.nz provided by the Electricity Authority (New Zealand), licensed [CC BY 4.0](https://www.emi.ea.govt.nz/LegalInformation/). The sample files under `src/test/resources/emi/` are trimmed extracts of September 2026 EMI files.

- [Final energy prices by month](https://www.emi.ea.govt.nz/Wholesale/Datasets/DispatchAndPricing/FinalEnergyPrices/ByMonth)
- [Generation_MD](https://www.emi.ea.govt.nz/Wholesale/Datasets/Generation/Generation_MD)

## Next

- Widen the window to 36 months and measure load time and table size
- `ref.node` and `ref.plant` reference tables (island, region, normalised fuel)
- `analytics` views for the MCP server (`daily_node_price`, `daily_fuel_mix`, `price_spikes`)
- Daily scheduling (`@Scheduled` + ShedLock locally, EventBridge + Fargate on AWS running the batch mode)
