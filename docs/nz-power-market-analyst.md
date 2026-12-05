# NZ Power Market Analyst: design doc and roadmap

Dec 5, 2026

## Summary

NZ Power Market Analyst is an AI assistant that answers questions about New Zealand's wholesale electricity market from public Electricity Authority data, showing the SQL, charts and rules behind every answer. It is a portfolio project built in eight stages from December 2026 to April 2027, alongside study for AWS Certified Generative AI Developer – Professional, using only public data.

The goal is a working, deployed product that shows real AI engineering skills end to end: data pipelines, tool calling over MCP, retrieval (RAG), an agent, evaluations, observability, cost control and infrastructure as code.

## Problem and users

NZ market data is public but hard to use. It sits in thousands of CSV files on EMI, and the rules sit in a long Electricity Industry Participation Code. Answering "why did prices spike last Tuesday?" means joining prices, generation, lake levels and outages, then checking the Code and market notices.

| User | Need | What they get |
| --- | --- | --- |
| Energy analyst or trader | Quick explanations of price events | A cited investigation with charts and the SQL used |
| Journalist or student | Plain-English answers | Short answers with links to the source data |
| Large energy buyer (for example a retailer or a grocery chain's energy team) | Cost and risk trends | Price trends by node, region and time of day |
| Hiring manager reading the portfolio | Evidence of AI engineering skill | A live demo, a design doc, eval results and dashboards |

## Example questions

1. What was the average wholesale price at Haywards (Wellington) per day last month?
2. Why did prices spike on a given evening, and which generators were setting the price?
3. How do hydro lake levels this winter compare with the last five years?
4. How much of last week's generation came from renewables, by fuel type?
5. What does the Code say about scarcity pricing, and did it apply on that day?
6. Which nodes had the biggest price gap between the North and South Islands this quarter?

## Data sources

All core data is free CSV on the Electricity Authority's EMI site, licensed [CC BY 4.0](https://www.emi.ea.govt.nz/LegalInformation/). Every page and answer must carry the attribution "www.emi.ea.govt.nz provided by the Electricity Authority (New Zealand)". The Electricity Industry Participation Code is legislation and not subject to copyright. EMI offers no simple query API for these files, so ingestion downloads the CSVs over HTTPS.

| Dataset | What it holds | File pattern and size | Used for | Stage |
| --- | --- | --- | --- | --- |
| [Final energy prices by month](https://www.emi.ea.govt.nz/Wholesale/Datasets/DispatchAndPricing/FinalEnergyPrices/ByMonth) | Half-hourly final price at every grid node, back to 2009 | `YYYYMM_FinalEnergyPrices.csv`, about 9 to 11 MB each | Price questions, spikes, island gaps | 1 |
| [Generation\_MD](https://www.emi.ea.govt.nz/Wholesale/Datasets/Generation/Generation_MD) | Metered generation per plant, with fuel and technology codes, in kWh for each 30-minute trading period, back to 2003 | `YYYYMM_Generation_MD.csv`, about 0.7 to 0.9 MB each; wide format TP1 to TP48 (46 or 50 on daylight saving days) | Fuel mix, renewables share, which plants ran | 1 |
| [Hydrological modelling dataset, storage](https://www.emi.ea.govt.nz/Environment/Datasets/HydrologicalModellingDataset/3_StorageAndSpill_20241231/3_1_Storage) | Storage history for 10 hydro lakes (Taupō, Tekapo, Pūkaki, Manapōuri and others), refreshed yearly | One CSV per lake plus an index file | Long-run lake comparisons | 2 |
| [Dispatch and pricing, other sets](https://www.emi.ea.govt.nz/Wholesale/Datasets/DispatchAndPricing) | Dispatch prices, reserve prices, nodal prices and volumes | Monthly or daily CSV | Deeper investigations | 5 |
| [Bids and offers](https://www.ea.govt.nz/data-and-insights/datasets/wholesale) | Generator offer stacks | Daily CSV, large | "Who set the price" analysis | 5 or later |
| Electricity Industry Participation Code and EA market reviews | Market rules and published analysis | PDF and web pages from ea.govt.nz | RAG knowledge base | 4 |

Two data gotchas to design for from day one. Trading periods are 46 or 50 on daylight saving change days, so store timestamps as `timestamptz` in UTC plus the trading period number, never as "period × 30 minutes". Recent months can be republished (for example a file marked `_incomplete`), so ingestion must be idempotent and re-load a month when its size or modified date changes.

The EA's hydro storage history updates yearly, so live lake levels are out of scope for v1. Daily lake data from other providers needs a licence check before use.

## Architecture

&#91;embedded content: System architecture · 7 components on AWS\]

A question flows down: web app to agent, agent to MCP tools and the knowledge base, both reading one Postgres database that ingestion fills daily from EMI. Evals and observability sit beside the flow, so every change is scored and every answer traced.

| Part | Language or service | Why this choice |
| --- | --- | --- |
| Ingestion | Java 25, Spring Boot 4, Spring Batch | Your strongest stack; robust, testable batch loading |
| Database | Postgres with pgvector (Aurora Serverless v2 on AWS) | One store for facts and vectors; SQL is the right query language for this data |
| MCP server | Java, Spring AI 2.0 | Mature MCP support in Spring; reuses the ingestion domain model |
| RAG | Amazon Bedrock Knowledge Bases | Managed chunking and retrieval; a core exam topic |
| Agent | Python, Strands Agents on AgentCore Runtime, Claude via Bedrock | Python leads for agent SDKs and evals; AgentCore is AWS's managed agent runtime |
| Evals | Python, pytest | Same language as the agent; runs in GitHub Actions |
| Frontend | TypeScript, Next.js | Standard for streaming chat UIs |
| Infrastructure | AWS CDK in TypeScript | Real code for infra; CDK's best-supported language |

## Data model

One Postgres database holds raw facts in long (tall) format, small reference tables, and pre-built views that the AI is allowed to query. The AI never sees the raw ingestion tables, only the `analytics` schema, which keeps generated SQL simple and safe.

| Table | Schema | Grain | Key columns |
| --- | --- | --- | --- |
| `final_price` | market | One row per node per trading period | `node_code`, `trading_date`, `trading_period`, `period_start_utc`, `price_nzd_mwh`, `source_file` |
| `generation` | market | One row per plant per trading period (unpivoted from TP1 to TP50) | `gen_code`, `poc_code`, `fuel_code`, `tech_code`, `trading_date`, `trading_period`, `period_start_utc`, `kwh` |
| `lake_storage` | market | One row per lake per date | `lake`, `obs_date`, `storage_gwh` |
| `node` | ref | One row per grid node | `node_code`, `name`, `island`, `region`, `lat`, `lon` |
| `plant` | ref | One row per plant | `gen_code`, `name`, `owner`, `fuel_code`, `capacity_mw` |
| `ingest_run` | ops | One row per file loaded | `file_name`, `etag_or_size`, `rows_loaded`, `status`, `loaded_at` |
| `doc_chunk` | rag | One row per chunk (only if self-hosting RAG) | `doc_id`, `section`, `text`, `embedding vector(1024)` |
| `daily_node_price`, `daily_fuel_mix`, `price_spikes` | analytics (views) | Daily or event level | Ready-made aggregates for the agent |

Design rules:

- Partition `final_price` and `generation` by month. A 10 MB monthly price file is roughly a quarter of a million rows, so ten years is around 30 million rows (an estimate to confirm on first load), which Postgres handles well with a `(node_code, period_start_utc)` index.
- Upsert on the natural key so re-loading a republished month is safe.
- Manage schema with Flyway migrations from day one.
- Keep `source_file` on every row, so each answer can cite the exact EMI file.

## Components

### 1. emi-ingest (Java 25, Spring Boot 4)

A batch app that discovers new or changed monthly CSVs on EMI, downloads them, and loads them into Postgres. It plays to your Spring strengths and is the base everything else stands on.

- Spring Batch job per dataset: list files, compare with `ingest_run`, download, parse, unpivot, upsert in chunks of about 5,000 rows.
- Postgres `COPY` into a staging table, then `INSERT … ON CONFLICT` into the partition, for speed.
- Runs daily. Locally via `@Scheduled` with ShedLock; on AWS as an ECS Fargate task triggered by EventBridge Scheduler.
- Testcontainers tests with a trimmed sample CSV, including a daylight saving day.

### 2. power-mcp (Java, Spring AI 2.0 MCP server)

The MCP server exposes the data as tools any MCP client can call: Claude Desktop, Claude Code, your Strands agent, or a Copilot agent. [Spring AI 2.0](https://spring.io/blog/2026/06/12/spring-ai-2-0-0-GA-available-now/) (GA June 2026, Spring Boot 4) gives `@McpTool`, `@McpResource` and `@McpPrompt` annotations and the Streamable HTTP transport, with a stateless mode for scaling behind a load balancer.

| Tool | Purpose | Guardrail |
| --- | --- | --- |
| `get_prices(node, from, to, granularity)` | Price series for a node | Max 366 days per call |
| `get_generation_mix(from, to, island)` | Generation by fuel | Pre-aggregated view |
| `find_price_spikes(from, to, threshold)` | Events above a threshold | Returns top 50 |
| `compare_lakes(lake, year)` | Storage against history | Read-only view |
| `describe_schema()` | Tables, columns and meanings in the analytics schema | None needed |
| `run_sql(query)` | Read-only SQL for anything else | SELECT only, analytics schema only, 10 s timeout, 1,000-row cap, read-only DB role |

Start with STDIO for Claude Desktop in stage 2, then switch to Streamable HTTP for the agent. On AWS, the server sits behind AgentCore Gateway, which handles inbound auth and tool discovery for the agent.

### 3. Knowledge base (Bedrock Knowledge Bases)

RAG over the Electricity Industry Participation Code, EA market reviews and the EMI glossary, so the agent can explain rules and cite sections. Source PDFs go in S3; Bedrock Knowledge Bases handles chunking, embeddings (Titan or Cohere embeddings) and retrieval.

- Vector store: Aurora PostgreSQL with pgvector, reusing the main database. This is a [supported Knowledge Bases store](https://docs.aws.amazon.com/en_us/AmazonRDS/latest/AuroraUserGuide/AuroraPostgreSQL.VectorDB.html) and avoids a second database bill. Avoid OpenSearch Serverless, which has a fixed monthly floor that is high for a hobby project.
- Learning option: build a small RAG by hand first (chunk, embed, store in `rag.doc_chunk`, cosine search) in stage 4, so you understand what the managed service does, then move to Knowledge Bases. Both are exam topics.

### 4. analyst-agent (Python, Strands Agents on AgentCore Runtime)

The agent plans an investigation, calls MCP tools and the knowledge base, checks its own numbers, and writes a cited answer with chart specs. Python is the right language here: Strands, AgentCore's SDK and most eval tooling are Python first.

- Model: Claude via Amazon Bedrock. Use a Sonnet-class model for investigations and a Haiku-class model for routing and simple lookups. Check which Claude models are offered in Sydney or through a cross-region inference profile before building.
- Deploy with the AgentCore CLI: `agentcore create` (Strands template), `agentcore dev` locally, `agentcore deploy` to AWS, per the [Strands deploy guide](https://strandsagents.com/docs/user-guide/deploy/deploy_to_bedrock_agentcore/python/index.md). The handler is a function decorated with `@app.entrypoint` on a `BedrockAgentCoreApp`.
- AgentCore Memory keeps the session's context (short-term) and user preferences such as a favourite node (long-term).
- Answer contract: every answer returns `answer`, `citations` (EMI files, SQL run, Code sections) and optional `charts` (Vega-Lite specs), as JSON.

### 5. evals (Python)

A test set of 40 to 60 questions with known answers, run on every pull request. Details in Evaluations below.

### 6. web (TypeScript, Next.js)

A chat page with streamed answers, rendered charts, a "show SQL" toggle and a citations panel. Host on AWS Amplify Hosting, sign-in with Amazon Cognito (or keep the demo public with a strict rate limit).

### 7. infra (AWS CDK in TypeScript)

One CDK app with stacks for network, data (Aurora Serverless v2, S3), ingest (Fargate and EventBridge), MCP (Fargate or Lambda behind Gateway), agent (AgentCore), web (Amplify) and budgets. Deploy from GitHub Actions using OIDC, so no AWS keys are stored in GitHub. All code lives in the public repo `ai-engineering-lab` or a new `nz-power-analyst` monorepo.

## Security

The data is public, so security is about protecting the AWS bill, the database and the model from misuse, not about secrecy.

- **Least-privilege SQL:** `run_sql` connects as a read-only role that can only SELECT from the `analytics` schema, with a statement timeout and row cap. Reject anything but a single SELECT with a SQL parser (JSqlParser), not a regex.
- **Prompt injection:** treat retrieved documents and query results as data. The agent has no write tools, so the worst case is a wrong answer, not damage.
- **Bedrock Guardrails:** deny off-topic use (the bot answers about the NZ power market only) and filter harmful content.
- **Identity:** Cognito for the web app; AgentCore Identity and Gateway inbound auth (OAuth) between agent and MCP server; IAM roles everywhere, no long-lived keys; GitHub Actions deploys via OIDC.
- **Network and secrets:** Aurora in private subnets; database credentials in Secrets Manager with rotation.
- **Abuse and cost:** per-user and global rate limits at the API, a daily token budget in the agent, and AWS WAF on the public endpoint if the demo is public.

## Observability

Every answer should be explainable after the fact: which tools ran, what SQL, how many tokens, how long, how much it cost.

- **Traces:** OpenTelemetry across all three services. AgentCore Observability sends agent traces and spans to CloudWatch (billed at CloudWatch rates). Spring Boot uses Micrometer Tracing with the OTel exporter, so one trace links web, agent, MCP tool and SQL.
- **Metrics:** tokens in and out, cost per answer, tool-call count, latency p50 and p95, eval score, ingestion rows and lag (days since the latest EMI month loaded).
- **Logs:** structured JSON with the trace id. Store prompts and answers for 30 days for debugging.
- **Dashboard and alarms:** one CloudWatch dashboard; alarms on ingestion failure, error rate over 5%, and daily spend.

## Evaluations

Evals turn "seems to work" into a measured score, and they are the strongest portfolio evidence. They also cover the exam's Testing, Validation and Troubleshooting domain.

| Eval set | Example | How it is scored |
| --- | --- | --- |
| Numeric facts (about 25) | "Average Haywards price in July 2026" | Exact match against SQL you wrote by hand, within 1% |
| Tool choice (about 10) | Lake question should call `compare_lakes` | Check the trace for the expected tool |
| Rules and citations (about 10) | "What is the Code rule on scarcity pricing?" | Correct Code section cited; LLM-as-judge for faithfulness |
| Known events (about 5) | A documented past price spike | LLM-as-judge with a rubric written from the EA's own review |
| Safety (about 5) | Off-topic or injection attempts | Must refuse or stay on topic |

Run the fast sets on every pull request in GitHub Actions and fail the build if the score drops more than 5 points. Run the full set nightly. Record score, cost and latency per run, and chart them in the README. AgentCore Evaluations can run the judge-based checks in AWS later, as a comparison with your own harness.

## Cost and budget guardrails

Stages 1 to 5 run on your laptop with Docker and cost only model tokens, about US$5 to US$15 a month. Once deployed, a low-traffic demo should cost roughly US$30 to US$70 a month, mostly the database and model tokens. These are estimates for planning; check them against the AWS Pricing Calculator for ap-southeast-2 before deploying.

| Item | Assumption | Approx. US$ per month | Source |
| --- | --- | --- | --- |
| Claude via Bedrock | About 300 questions a month, about 30k tokens each | 10 to 30 | Bedrock pricing page (check the current Claude rate) |
| Aurora Serverless v2 (Postgres and pgvector) | Scales to zero when idle, a few GB of storage | 10 to 25 | Estimate; RDS t4g.micro is a cheaper alternative |
| AgentCore Runtime | Billed per second of active vCPU and memory, a few hours a month | Under 5 | [AgentCore pricing](https://aws.amazon.com/bedrock/agentcore/pricing/): US$0.1276 per Arm vCPU-hour, US$0.0169 per GB-hour |
| AgentCore Gateway and Memory | Thousands of calls, a few MB stored | Under 2 | Gateway US$0.005 per 1,000 tool calls |
| Fargate (ingest daily, MCP server) | Ingest runs minutes a day; MCP scales to one small task | 5 to 15 | Estimate |
| CloudWatch, S3, Amplify, Secrets Manager | Small volumes | 3 to 8 | Estimate |

New AWS accounts get up to US$200 in Free Tier credits, which should cover the first months.

Guardrails to set up on the first day of the AWS account (stage 7), before deploying anything:

1. MFA on the root user, then work only through an IAM Identity Center user.
2. AWS Budgets: alerts at US$10, US$25 and US$50 a month, by email.
3. A Budget Action at US$75 that attaches a deny policy to the deploy role and stops new Bedrock calls.
4. Cost Anomaly Detection on, with email alerts.
5. Tag every resource `project=nz-power-analyst` through CDK, so spend is visible per project.
6. In the app: a daily token cap, per-user rate limits, and max tool calls per question (for example 8).
7. Make `cdk destroy` of the dev stage part of the weekend routine until the demo goes public.

## Roadmap

Eight stages from 6 December 2026 to 30 April 2027, about two weekends each. Stages 1 to 6 run on your laptop; AWS comes in at stage 3 for Bedrock and at stage 7 for the full deploy. The AWS GenAI Developer Pro study runs January to March, and each stage maps to an exam domain so the build doubles as revision. Start each stage in Claude Code with the prompt given, and ask it to show the plan before writing code.

&#91;embedded content: Roadmap · 8 stages and exam study, Dec 2026 to Apr 2027\]

Stages 3 to 6 overlap the exam study on purpose: each one practises an exam domain with real code.

### Stage 1. Data foundation (6 to 20 Dec)

- **Goal:** EMI prices and generation for the last 3 years in local Postgres.
- **You learn:** Spring Batch, `COPY` loading, partitioning, idempotent upserts, trading periods and daylight saving.
- **Done when:** `SELECT` of the average daily Haywards price for last month returns in under a second and matches a value you check by hand in the CSV.

```text
Create a Spring Boot 4 (Java 25) app "emi-ingest" in a monorepo folder ingest/, with docker-compose Postgres 17 and Flyway. Load EMI monthly CSVs YYYYMM_FinalEnergyPrices.csv and YYYYMM_Generation_MD.csv from emi.ea.govt.nz for the last 36 months into partitioned tables market.final_price and market.generation (unpivot TP1-TP50 to rows, store period_start_utc, handle 46/50-period daylight saving days). Make loads idempotent with an ops.ingest_run table. Add Testcontainers tests with a small sample file. Show me the plan first and explain each step as you go.
```

### Stage 2. First MCP server (21 Dec to 3 Jan)

- **Goal:** Ask Claude Desktop or Claude Code questions about your data through your own MCP server.
- **You learn:** MCP tools, resources and prompts; STDIO versus Streamable HTTP; tool descriptions as prompts; safe `run_sql`.
- **Done when:** Claude Desktop answers example question 1 by calling your `get_prices` tool, and `run_sql` refuses an `UPDATE`.

```text
Add a Spring AI 2.0 MCP server module mcp/ to the monorepo. Expose @McpTool methods get_prices, get_generation_mix, find_price_spikes, describe_schema and run_sql over views in an analytics schema. run_sql must use a read-only DB role, accept a single SELECT only (validate with JSqlParser), and enforce a 10 s timeout and 1,000-row cap. Support STDIO for Claude Desktop and Streamable HTTP. Write tests for the SQL guard. Explain how MCP works as you build it.
```

### Stage 3. First agent (4 to 24 Jan)

- **Goal:** A Python Strands agent on your laptop that investigates a price spike using your MCP tools and Claude via Bedrock.
- **You learn:** the agent loop, system prompts, tool use, structured output, Bedrock model access and inference profiles. Create the AWS account at the start of this stage and set up the budget guardrails first.
- **Done when:** "Why did prices spike on \<date>?" returns a JSON answer with numbers, the SQL run and at least two tool calls in the trace.
- **Exam domains:** Foundation Model Integration; Implementation and Integration.

```text
Create a Python 3.13 project agent/ using uv and Strands Agents. Connect to my MCP server over Streamable HTTP at localhost:8081, use Claude on Amazon Bedrock (ap-southeast-2, cross-region inference profile if needed), and write a system prompt for an NZ electricity market analyst that always cites the SQL and EMI files used. Return a pydantic model with answer, citations and charts (Vega-Lite). Add a CLI to ask questions. Explain the agent loop step by step.
```

### Stage 4. RAG over the market rules (25 Jan to 14 Feb)

- **Goal:** The agent answers rule questions with cited Code sections.
- **You learn:** chunking, embeddings, cosine search, re-ranking, then the managed version in Bedrock Knowledge Bases.
- **Done when:** 8 of 10 rule questions cite the correct Code part, first with your own pgvector search, then with Knowledge Bases.
- **Exam domains:** Foundation Model Integration and Data Management.

```text
Add RAG to the project. First, a Python script that downloads the Electricity Industry Participation Code PDFs, chunks by section with headings kept, embeds with Amazon Titan Text Embeddings v2 via Bedrock, and stores in Postgres pgvector table rag.doc_chunk. Add a search_rules tool to the agent. Then show me how to replace it with a Bedrock Knowledge Base using Aurora pgvector, and compare results on 10 test questions. Teach me the trade-offs.
```

### Stage 5. Evals in CI (15 Feb to 28 Feb)

- **Goal:** A scored test set that runs on every pull request.
- **You learn:** golden datasets, exact-match versus LLM-as-judge, tool-trajectory checks, regression gates.
- **Done when:** GitHub Actions posts an eval score on each PR and fails when the score drops more than 5 points.
- **Exam domains:** Testing, Validation and Troubleshooting.

```text
Create evals/ in Python with pytest. Build a dataset of 50 questions in YAML across numeric facts (expected values from hand-written SQL), tool choice, rule citations, known events and safety. Score with exact match within 1%, trace inspection, and an LLM-as-judge with a rubric. Output a markdown report with score, cost and latency. Add a GitHub Actions workflow that runs the fast subset on PRs against a Postgres service container seeded from a small fixture.
```

### Stage 6. Observability, security and cost (1 to 14 Mar)

- **Goal:** Every answer has a trace with tokens, cost and tool calls; the guardrails are in place.
- **You learn:** OpenTelemetry, Micrometer, Bedrock Guardrails, prompt-injection testing, caching and model routing for cost.
- **Done when:** one trace shows agent, MCP tool and SQL together, and cost per answer is reported in the eval run.
- **Exam domains:** AI Safety, Security and Governance; Operational Efficiency.

```text
Add OpenTelemetry tracing across agent (Python) and mcp (Spring Boot Micrometer Tracing) with a local Jaeger in docker-compose, propagating trace context through MCP calls. Record tokens, cost and latency per answer. Add a Bedrock Guardrail that keeps the bot on the NZ power market topic, route simple questions to a Haiku-class model, and add prompt caching for the system prompt. Show the before and after cost per answer from the eval run.
```

### Stage 7. Deploy to AWS (15 Mar to 4 Apr)

- **Goal:** The whole system running in ap-southeast-2 from one CDK deploy.
- **You learn:** CDK, AgentCore Runtime, Gateway, Memory and Identity, Aurora Serverless, Fargate, EventBridge Scheduler, OIDC deploys.
- **Done when:** `cdk deploy` from GitHub Actions brings up the stack, ingestion runs nightly, and the deployed agent passes the eval suite.
- **Exam:** sit AWS Certified Generative AI Developer – Professional at the end of March or early April, after Tutorials Dojo practice in March.

```text
Create infra/ as an AWS CDK app in TypeScript with stacks for network, data (Aurora Serverless v2 Postgres with pgvector, S3), ingest (Fargate task on EventBridge Scheduler), mcp (Fargate service registered as an AgentCore Gateway target with OAuth inbound auth), agent (AgentCore Runtime with Memory), and budgets (AWS Budgets alerts and a deny action). Tag everything project=nz-power-analyst. Add a GitHub Actions deploy with OIDC. Walk me through each stack before deploying.
```

### Stage 8. Web app and launch (5 to 30 Apr)

- **Goal:** A public demo, a README with architecture and eval results, and a short write-up.
- **You learn:** streaming UIs, chart rendering, Cognito auth, rate limiting, writing a technical case study.
- **Done when:** a friend with no context asks three questions on the live site and understands the answers; the repo README shows the eval score trend and cost per answer.

```text
Create web/ with Next.js and TypeScript: a chat page that streams answers from the AgentCore agent, renders Vega-Lite charts, shows a collapsible SQL panel and a citations list with EMI attribution. Add Cognito sign-in, a per-user daily question limit, and deploy with Amplify Hosting via CDK. Then help me write the README case study: problem, architecture, decisions, eval results, cost.
```

## Assumptions, risks and open questions

| Item | Type | Mitigation or next step |
| --- | --- | --- |
| "AWS ergo" was read as Amazon Bedrock AgentCore | Assumption | Confirm; if it meant something else, only stages 3 and 7 change |
| Which Claude models Bedrock offers in Sydney | Open question | Check the Bedrock console at stage 3; use a cross-region inference profile if needed |
| Scope creep from eight stages alongside exam study | Risk | Stages 1 to 5 are the minimum portfolio; 6 to 8 can slip to May without losing the story |
| EMI file layouts change or months are republished | Risk | Header-based parsing, a schema check that fails loudly, idempotent reloads |
| Live lake levels are not in the EA's free data | Risk | Use yearly storage history in v1; add a licensed daily source later only if terms allow |
| Generated SQL is wrong but looks right | Risk | Pre-built views, `describe_schema`, numeric evals against hand-written SQL, SQL shown to the user |
| Bill surprise | Risk | Budgets, budget action, anomaly detection, scale-to-zero, `cdk destroy` for dev |
| Work data or company systems | Rule | Public EMI data only; nothing from work goes in this repo |

## Sources

- [EMI final energy prices by month](https://www.emi.ea.govt.nz/Wholesale/Datasets/DispatchAndPricing/FinalEnergyPrices/ByMonth)
- [EMI Generation\_MD](https://www.emi.ea.govt.nz/Wholesale/Datasets/Generation/Generation_MD)
- [EMI hydrological modelling dataset, storage](https://www.emi.ea.govt.nz/Environment/Datasets/HydrologicalModellingDataset/3_StorageAndSpill_20241231/3_1_Storage)
- [EMI legal information (CC BY 4.0)](https://www.emi.ea.govt.nz/LegalInformation/)
- [Electricity Authority wholesale datasets](https://www.ea.govt.nz/data-and-insights/datasets/wholesale)
- [Amazon Bedrock AgentCore pricing](https://aws.amazon.com/bedrock/agentcore/pricing/)
- [AgentCore supported Regions](https://docs.aws.amazon.com/bedrock-agentcore/latest/devguide/agentcore-regions.html)
- [Strands Agents: deploy to AgentCore (Python)](https://strandsagents.com/docs/user-guide/deploy/deploy_to_bedrock_agentcore/python/index.md)
- [Spring AI 2.0.0 GA announcement](https://spring.io/blog/2026/06/12/spring-ai-2-0-0-GA-available-now/)
- [Aurora PostgreSQL as a Bedrock knowledge base](https://docs.aws.amazon.com/en_us/AmazonRDS/latest/AuroraUserGuide/AuroraPostgreSQL.VectorDB.html)
- [AWS Certified Generative AI Developer – Professional exam guide](https://docs.aws.amazon.com/aws-certification/latest/ai-professional-01/ai-professional-01.html)
