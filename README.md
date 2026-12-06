# Food RAG: answering questions about food composition and allergens

Semester project B261, Czech Technical University in Prague, Faculty of Electrical Engineering.
Topic: *Prototyp systému RAG pro analýzu složení potravin a alergenů s využitím databáze Open Food Facts*.
Supervisor: Ing. Ondřej Kuželka, Ph.D.

A prototype that answers questions about food composition, allergens and nutrition using
Retrieval-Augmented Generation (RAG) over a subset of the Open Food Facts database. It combines semantic
search with deterministic filters on structured data, cites the products every answer is based on, and keeps
declared allergens, possible traces and missing information apart.

## Stack
Java 21, Spring Boot, Spring AI, PostgreSQL with pgvector, Ollama (local models), Docker Compose.
Data preparation and indexing in Python with DuckDB.

## Status

| Part | Status |
|---|---|
| Data selection, cleaning and data model ([`docs/DATA.md`](docs/DATA.md)) | Done: 5,888 Czech products |
| Architecture ([`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)) | Done |
| Database (PostgreSQL + pgvector) | Done |
| Indexing: products and `bge-m3` vectors in the database (`scripts/04_index_products.py`) | Done |
| Backend: REST API, vector and hybrid search, allergen and nutrition filters, answers with citations, refusals, answer log | Done, 30 unit tests |
| Evaluation: 24 test queries, precision@5, MRR, safety, refusals, latency, vector vs hybrid ([`eval/metrics.md`](eval/metrics.md)) | Done |
| Docker Compose for the whole system ([`docs/RUN.md`](docs/RUN.md)) | Done |

Main result of the evaluation: among the top 5 products of 12 queries with allergen or nutrition limits, vector-only
search returned 47 products that break the limits, hybrid search none.

## API
| Endpoint | Returns |
|---|---|
| `GET /api/health` | Whether the application runs and how many products are in the database |
| `POST /api/search` | The products closest to the question, in `VECTOR` or `HYBRID` mode, with allergen statuses and nutrition values |
| `POST /api/ask` | An answer from the language model that cites the products by EAN, or a refusal with its reason; every answer is logged |

A simple demo page for trying the system in a browser runs at `http://localhost:8081/`
(`backend/src/main/resources/static/index.html`). It calls the same endpoints.

Both POST endpoints take the same body, for example
`{"question": "hořká čokoláda", "excludeAllergens": ["milk"], "tracesPolicy": "EXCLUDE", "maxPer100g": {"sugars": 30}}`.

## Data pipeline
Run in this order from the project root. On Windows use `.venv\Scripts\python.exe` instead of `python`.

| Step | Script | Reads | Writes |
|---|---|---|---|
| 1 | `scripts/01_explore_data.py` | `data/food.parquet` | `reports/schema.txt`, `countries.csv`, `fill_rates.csv` |
| 2 | `scripts/02_prepare_corpus.py` | `data/food.parquet` | `data/products_clean.parquet`, `reports/filter_funnel.csv`, `corpus_summary.txt` |
| 3 | `scripts/03_enrich_corpus.py` | `data/products_clean.parquet` | `data/corpus.parquet`, `reports/corpus_enrichment.txt` |
| 3b | `scripts/03b_language_check.py` | `data/corpus.parquet` | `reports/language_distribution.csv` |
| 4 | `scripts/04_index_products.py` | `data/corpus.parquet`, Ollama `bge-m3` | table `products` in PostgreSQL, `reports/index_summary.txt` |
| 5 | `scripts/05_run_evaluation.py` | `eval/queries.json`, running backend | `eval/results/run-*.json`, `eval/labels.csv` |
| 6 | `scripts/06_evaluation_metrics.py` | latest run, `eval/labels.csv` | `eval/metrics.md`, `eval/metrics_per_query.csv` |

Step 1 only measures the raw data. Step 2 selects Czech products and applies quality filters.
Step 3 cleans the text and allergen tags and builds `doc_text`, the text that will be embedded.
Step 3b counts languages. Step 4 embeds every product and stores it in the database (needs Docker and Ollama running).

## Tools
| Tool | What it does |
|---|---|
| `tools/view_corpus.py` | Builds `data/corpus_view.html`, a page to search the corpus and try allergen filters |
| `tools/embedding_demo.py` | Embeds a few texts with the Ollama model `bge-m3` and prints their cosine similarities |

## Running
Short version (details, data loading, tests and troubleshooting in [`docs/RUN.md`](docs/RUN.md)):

    ollama pull bge-m3                        (embedding model)
    ollama pull qwen2.5:3b                    (language model for the answers)
    docker compose up -d --build              (database + backend on http://localhost:8081)
    docker compose --profile index run --rm indexer     (first time only: load data/corpus.parquet into the database)

## Layout
    backend/   Spring Boot application (REST API, search, answers, log) and its tests
    scripts/   data pipeline and evaluation, numbered in the order they run
    eval/      test queries, raw results, relevance labels and computed metrics
    tools/     helpers for looking at the data
    reports/   numbers produced by the scripts (used in the written report)
    docs/      data description (DATA.md), architecture (ARCHITECTURE.md), how to run (RUN.md)
    data/      large files (not in git)

Data: Open Food Facts, ODbL (attribution required, see docs/DATA.md).
