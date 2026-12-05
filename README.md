# NZ Power Market Analyst

An AI assistant that answers questions about New Zealand's wholesale electricity market from public Electricity Authority (EMI) data, showing the SQL, charts and rules behind every answer.

It is built in stages from December 2026 to April 2027: data ingestion, an MCP server, an agent, RAG, evals, observability and an AWS deployment. See the [design doc and roadmap](docs/nz-power-market-analyst.md).

## Repo layout

```
nz-power-analyst/
├── compose.yaml            local infrastructure shared by all services (Postgres 17)
├── .env.example            copy to .env; read by compose.yaml and the services
├── pom.xml                 Maven aggregator so IntelliJ imports every Java service
├── .run/                   shared IntelliJ run configurations
├── docs/                   design doc and roadmap
├── services/
│   └── emi-ingest/         Java 25 · Spring Boot 4 · Spring Batch: EMI CSVs → Postgres
└── data/                   downloaded EMI files (gitignored)
```

Coming next, following the roadmap: `services/power-mcp` (Spring AI MCP server), `services/agent` (Python Strands agent), `evals/`, `infra/` (AWS CDK) and `web/` (Next.js).

## Services

| Service | What it does | Stack | Status |
|---|---|---|---|
| [emi-ingest](services/emi-ingest/) | Loads EMI final prices and generation into partitioned Postgres tables, idempotently; REST API + Swagger UI to start loads and view the data | Java 25, Spring Boot 4.2, Spring Batch, springdoc, Flyway, Postgres | 🔨 In progress |

## Quick start (Windows)

Needs Java 25, Docker Desktop and IntelliJ IDEA.

1. Clone the repo and copy `.env.example` to `.env` in the repo root. Set `POSTGRES_PASSWORD`.
2. Open the **repo root** folder in IntelliJ. It imports `services/emi-ingest` as a Maven module.
3. Pick **EmiIngestApplication** in the run configurations drop-down and run it. Postgres starts from `compose.yaml`, Flyway migrates, and the API comes up with Swagger UI at http://localhost:8080/swagger-ui.html. Start a load with `POST /api/ingest`. **EmiIngestApplication (batch)** instead loads the configured window once and exits.

From a terminal instead: `cd services\emi-ingest` then `.\mvnw.cmd spring-boot:run`.

## Data source and licence

Data: www.emi.ea.govt.nz provided by the Electricity Authority (New Zealand), licensed [CC BY 4.0](https://www.emi.ea.govt.nz/LegalInformation/). Only public data is used in this repo.
