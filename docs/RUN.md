# Running the system

This guide starts the whole system on one computer: the database and the backend run in Docker, the models run
in Ollama. It also explains how to load the data, run the tests and repeat the evaluation.

## What runs where

| Part | Where | Port (this computer only) |
|---|---|---|
| PostgreSQL 17 + pgvector (`db`) | Docker | 15432 |
| Backend, Spring Boot (`backend`) | Docker | 8081 |
| Ollama with `bge-m3` and `qwen2.5:3b` | this computer (default) or Docker (optional) | 11434 |
| Data pipeline and indexer (Python) | this computer, or the `indexer` service in Docker | - |

## Requirements

- Docker Desktop (or Docker Engine with Compose)
- Ollama (https://ollama.com) with the two models:

      ollama pull bge-m3
      ollama pull qwen2.5:3b

  The models need about 3 GB of disk and, to answer quickly, a GPU with at least 4 GB of memory.
- Only for preparing the data: Python 3.12 (see "Loading the data")
- Only for running the unit tests without Docker: Java 21

## Quick start

From the root folder of the repository:

    docker compose up -d --build

The first build downloads the Maven dependencies and takes a few minutes. Then check:

    docker compose ps                          (db: healthy, backend: running)
    curl http://localhost:8081/api/health      ({"status":"ok","products":5888})

If `products` is 0 or the request fails with an error about the table `products`, load the data first (next section).

Open the demo page in a browser: http://localhost:8081/ (question, allergens, nutrition limits, answer with
its sources). The same can be done directly through the API. Ask a question (PowerShell):

    $body = '{"question": "Které ovesné nápoje mají nejvýše 3 g cukru na 100 g?", "maxPer100g": {"sugars": 3}}'
    Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/ask -ContentType "application/json" -Body ([System.Text.Encoding]::UTF8.GetBytes($body))

or with curl (Linux, macOS):

    curl -X POST http://localhost:8081/api/ask -H "Content-Type: application/json" \
         -d '{"question": "oat drink with little sugar", "maxPer100g": {"sugars": 3}}'

The request fields are described in `backend/src/main/java/cz/cvut/fel/foodrag/api/SearchRequest.java`.

## Loading the data

The database starts empty. The table `products` is filled in two stages.

1. **Prepare the corpus** (once; needs the Open Food Facts export, see `docs/DATA.md`):

       python -m venv .venv
       .venv\Scripts\python.exe -m pip install -r requirements.txt      (Linux, macOS: .venv/bin/python)
       .venv\Scripts\python.exe scripts\01_explore_data.py
       .venv\Scripts\python.exe scripts\02_prepare_corpus.py
       .venv\Scripts\python.exe scripts\03_enrich_corpus.py

   The result is `data/corpus.parquet` (5,888 products).

2. **Index the products** (embeddings + database; needs the database and Ollama running). Either on this computer:

       .venv\Scripts\python.exe scripts\04_index_products.py

   or in Docker, without installing anything else:

       docker compose --profile index run --rm indexer

   Indexing takes about 10 minutes on a laptop with a GPU. Running it again replaces the table `products`.
   The answer log (table `ask_log`) is created by the backend on its first answer and is not touched.

## Ollama in Docker (optional)

For a computer without Ollama installed. Runs on the CPU, so answers are much slower.

    docker compose --profile ollama up -d ollama ollama-models     (downloads the models once, about 3 GB)
    set OLLAMA_BASE_URL=http://ollama:11434                         (PowerShell: $env:OLLAMA_BASE_URL="http://ollama:11434")
    docker compose up -d --build backend

## Running the backend without Docker

Useful while developing. Start only the database in Docker, then the backend with Maven:

    docker compose up -d db
    cd backend
    mvnw spring-boot:run          (Windows: .\mvnw.cmd spring-boot:run)

Stop the `backend` container first (`docker compose stop backend`), because both use port 8081.

## Tests

    cd backend
    mvnw test "-Dtest=AllergenStatusTest,NutrientsTest,PromptBuilderTest,CitationCheckerTest,AnswerServiceTest,AskLogRepositoryTest"

On Windows use `.\mvnw.cmd` instead of `mvnw`. 30 unit tests; they need neither the database nor the models.

## Evaluation

With the system running and the data loaded:

    .venv\Scripts\python.exe scripts\05_run_evaluation.py       (24 test queries, writes eval/results/ and eval/labels.csv)
    .venv\Scripts\python.exe scripts\06_evaluation_metrics.py   (writes eval/metrics.md)

`eval/labels.csv` holds the relevance labels (1 = relevant, 0 = not relevant); new products found in a later run are
added with an empty label and have to be labelled before the metrics are complete.

## The answer log

Every answer of `/api/ask` is stored in the table `ask_log`:

    docker exec -it rag-memory-db psql -U rag -d rag
    \pset pager off
    \x on
    SELECT id, created_at, question, refused, refusal_reason, cited_eans, retrieval_ms, generation_ms FROM ask_log ORDER BY id DESC LIMIT 5;

## Stopping and resetting

    docker compose stop          (stop, keep the data)
    docker compose down          (remove the containers, keep the data)
    docker compose down -v       (remove the containers and the database; the data must be indexed again)

## Problems

| Symptom | Cause and fix |
|---|---|
| `port is already allocated` for 8081 | The backend also runs with Maven, or another program uses 8081. Stop one of them. |
| Answers fail with `Connection refused` to Ollama | Ollama is not running, or it listens only on 127.0.0.1 and Docker cannot reach it. Start Ollama; if it still fails, set the environment variable `OLLAMA_HOST=0.0.0.0` for Ollama and restart it. |
| The first answer takes 10 or more seconds | Ollama loads the models into memory; later answers are faster. |
| Answers are slow every time | The two models do not fit into the GPU memory together. Keep `spring.ai.ollama.chat.num-ctx=4096`. |
