# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this repo is

The monorepo for **NZ Power Market Analyst**, a public portfolio project: an AI assistant over public NZ electricity market data from EMI. The design doc and stage roadmap are in `docs/nz-power-market-analyst.md`; keep work aligned with it. Everything here is public: use only public data, and never commit anything from the author's employer or personal details.

## Layout

- `services/<name>/`: one folder per deployable service, each self-contained with its own build (`pom.xml` + Maven wrapper for Java, `pyproject.toml` + uv for Python) and its own `README.md` (goal, what is learned, stack, how to run).
- `compose.yaml` (repo root): local infrastructure shared by all services. Add new local dependencies (e.g. Jaeger) here, not per service.
- `pom.xml` (repo root): Maven aggregator only, so IntelliJ imports every Java service. Add each new Java service to its `<modules>`.
- `.run/`: shared IntelliJ run configurations. Java services run with the **repo root** as working directory, so `compose.yaml`, `.env` and `data/` resolve from there (set via `spring-boot-maven-plugin` `workingDirectory` and the run configuration).
- Later stages add `evals/`, `infra/` (AWS CDK, TypeScript) and `web/` (Next.js) at the root.

When a service is added or its status changes, update the services table in `README.md`.

## Configuration and secrets

Configuration comes from environment variables, loaded locally from the gitignored repo-root `.env`. Any new variable must also be added to `.env.example` with an empty or placeholder value.

## Build and test

```bash
cd services/emi-ingest
./mvnw verify            # unit + Testcontainers tests (needs Docker)
./mvnw spring-boot:run   # starts Postgres from ../../compose.yaml, migrates, serves the API on :8080
./mvnw spring-boot:run -Dspring-boot.run.profiles=batch   # load the configured window once and exit
```

CI (`.github/workflows/emi-ingest.yml`) runs `./mvnw -B verify` for changes under `services/emi-ingest/`.

## Commits

Use conventional commit messages (`feat:`, `fix:`, `docs:`, `chore:`) with the service as the scope when a change touches only one, e.g. `feat(emi-ingest): add ref.node table`.
