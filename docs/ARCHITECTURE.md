# Architecture

The architecture is described with the **C4 model** (https://c4model.com), which shows a system at
increasing levels of detail:

1. **System context**: the system as one box, and who or what it interacts with.
2. **Containers**: the separately running programs and data stores.
3. **Components**: the parts inside the backend application.
4. **Code**: not drawn; at this level the source code is the documentation.

A runtime diagram (one request, step by step) completes the static views.

**Status:** all parts in the diagrams are implemented. Orange marks the components that carry the safety requirements.

## Requirements that shape the design
Taken from the project assignment:

- **Grounded answers.** Every answer is based on concrete product records and names them, with links to the
  source records. Answers that the retrieved records do not support are refused.
- **Safe allergen handling.** Filtering by allergens and nutrition limits is deterministic. Declared allergens,
  possible traces and missing information are kept apart; missing information is never treated as absence.
- **Hybrid search.** Semantic similarity is combined with filters on structured attributes, and compared with
  vector-only search.
- **Traceability.** Each answer is logged with the query, the sources used, the model, its parameters and the
  processing time.
- **Prescribed technology.** Java, Spring Boot, Spring AI, PostgreSQL with pgvector; started with Docker Compose.
- **Free and local.** Language and embedding models run locally (Ollama), on one laptop (16 GB RAM, 4 GB GPU).

## Level 1: System context

```mermaid
flowchart TB
    user["<b>User</b><br/><i>Person</i><br/>Asks about food composition,<br/>allergens and nutrition"]
    evaluator["<b>Evaluator</b><br/><i>Person</i><br/>Runs the test queries and<br/>measures search quality"]
    system["<b>Food RAG system</b><br/><i>Software system</i><br/>Answers questions with cited products,<br/>filters allergens and nutrition safely"]
    off["<b>Open Food Facts</b><br/><i>External data source</i><br/>Product database export<br/>(downloaded once)"]

    user -- "questions + allergy and nutrition limits (REST API)" --> system
    evaluator -- "test queries, reads results" --> system
    system -- "product data (one-time download)" --> off

    classDef person fill:#2f6b5a,stroke:#1d4a3d,color:#ffffff
    classDef sys fill:#3b6ea5,stroke:#24486e,color:#ffffff
    classDef ext fill:#8a8a85,stroke:#5e5e5a,color:#ffffff
    class user,evaluator person
    class system sys
    class off ext
```

The user is any client of the REST API (the demo page at http://localhost:8081/, a command-line tool or an API testing tool).
After the one-time download, the system works offline.

## Level 2: Containers

```mermaid
flowchart TB
    client["<b>User / Evaluator</b><br/><i>REST client</i>"]

    subgraph sys ["Food RAG system"]
        pipeline["<b>Data pipeline</b><br/><i>Python scripts 01-03b</i><br/>Selects, cleans and describes products"]
        files[("<b>Corpus files</b><br/><i>Parquet in data/</i><br/>corpus.parquet")]
        indexer["<b>Indexer</b><br/><i>Python script 04</i><br/>Loads products, stores embeddings"]
        db[("<b>Database</b><br/><i>PostgreSQL + pgvector, Docker</i><br/>Products, vectors, answer log")]
        backend["<b>Backend</b><br/><i>Java, Spring Boot, Spring AI</i><br/>REST API, search, filters, answers"]
        ollama["<b>Model server</b><br/><i>Ollama</i><br/>Chat model + embedding model"]
        evalr["<b>Evaluation</b><br/><i>Python scripts 05-06</i><br/>24 test queries, precision@5, safety, latency"]
    end

    pipeline -- "writes" --> files
    indexer -- "reads" --> files
    indexer -- "embeddings" --> ollama
    indexer -- "products + vectors" --> db
    client -- "HTTP / JSON" --> backend
    evalr -- "HTTP / JSON" --> backend
    backend -- "SQL" --> db
    backend -- "embed question, generate answer" --> ollama

    classDef person fill:#2f6b5a,stroke:#1d4a3d,color:#ffffff
    classDef done fill:#3b6ea5,stroke:#24486e,color:#ffffff
    class client person
    class pipeline,files,indexer,db,ollama,backend,evalr done
```

| Container | Technology | Responsibility | Status |
|---|---|---|---|
| Data pipeline | Python, DuckDB | Select Czech products, filter, clean, build `doc_text` (`docs/DATA.md`) | Implemented |
| Corpus files | Parquet | Final corpus of 5,888 products | Implemented |
| Indexer | Python | Load products into the database; get their embeddings from Ollama | Implemented |
| Database | PostgreSQL 17 + pgvector, Docker | Product table with vectors; log of answers and their sources (`ask_log`) | Implemented; 5,888 products with vectors |
| Backend | Java 21, Spring Boot, Spring AI, Docker | REST API; vector and hybrid search; filters; grounded answers; refusals; logging | Implemented; 30 unit tests |
| Model server | Ollama | Chat model (`qwen2.5:3b`) and embedding model (`bge-m3`) | In use |
| Evaluation | Python scripts calling the REST API | Run the test queries, compute precision@5, MRR, safety violations, refusals and latency, compare search modes | Implemented; results in `eval/metrics.md` |

The indexer and the backend use **the same embedding model in the same Ollama server**, so product vectors
and question vectors are comparable.

## Level 3: Components of the backend

```mermaid
flowchart TB
    request(["POST /api/ask"])
    response(["Answer + cited products"])

    subgraph backend ["Backend (Spring Boot)"]
        controller["<b>REST controller</b><br/>Validates the request"]
        filters["<b>Constraint filter</b><br/>Allergen statuses and<br/>nutrition limits → SQL"]
        retriever["<b>Retriever</b><br/>Mode: vector-only or hybrid<br/><i>embedding via Spring AI</i>"]
        guard["<b>Grounding guard</b><br/>Refuses when no product<br/>supports an answer"]
        prompt["<b>Prompt builder</b><br/>Question + products<br/>+ answering rules"]
        generator["<b>Answer generator</b><br/><i>chat model via Spring AI</i>"]
        citations["<b>Citation check</b><br/>Cited EANs must be<br/>among the found products"]
        log["<b>Provenance logger</b><br/>Query, sources, model,<br/>parameters, time"]
    end

    request --> controller
    controller --> filters
    filters -- "conditions" --> retriever
    retriever -- "top-k products" --> guard
    guard -- "enough evidence" --> prompt
    prompt --> generator
    generator --> citations
    citations --> response
    guard -. "refusal" .-> response
    controller -. "every request" .-> log

    classDef done fill:#3b6ea5,stroke:#24486e,color:#ffffff
    classDef safety fill:#f6e3c6,stroke:#a3440f,color:#1f1f1c
    classDef io fill:#ffffff,stroke:#8a8a85,color:#1f1f1c
    class controller,retriever,prompt,generator,citations,log done
    class filters,guard safety
    class request,response io
```

Orange components carry the safety requirements of the assignment: deterministic filtering and refusing
unsupported answers.

| Component | Responsibility |
|---|---|
| REST controller | Accepts the question and the structured limits (allergens to avoid, how to treat traces and unknown data, nutrition maxima) |
| Constraint filter | Turns the limits into exact SQL conditions using the allergen status model in `docs/DATA.md` |
| Retriever | Embeds the question; **vector-only** mode ranks all products by similarity, **hybrid** mode applies the filter conditions first and then ranks |
| Grounding guard | Refuses when no product passes the filters or when the best match is below the similarity threshold (0.45); after generation, refuses answers that do not cite any retrieved product |
| Prompt builder | Gives the model only the retrieved products (with EAN, link and allergen statuses) and the rule to answer from them only |
| Answer generator | Calls the chat model through Spring AI |
| Citation check | Accepts the answer only if it cites at least one found product; EANs that are not among them are reported. The response lists every source with EAN, name and link |
| Provenance logger | Stores query, limits, product EANs, model names, parameters (top-k, temperature, search mode) and processing time |

A second endpoint, `POST /api/search`, returns only the retrieved products without generating an answer.
The evaluation uses it to measure precision@k independently of the language model.

## Runtime view: one request

```mermaid
sequenceDiagram
    actor U as User
    participant B as Backend
    participant O as Ollama
    participant D as Database

    U->>B: POST /api/ask {question, excludeAllergens: [milk], maxPer100g: {sugars: 5}}
    B->>O: embed the question (bge-m3)
    O-->>B: question vector
    B->>D: SQL: exclude milk statuses, sugars at most 5 g, order by similarity, limit k
    D-->>B: top-k products with EAN, link, allergen statuses
    alt no product passes or matches are too weak
        B-->>U: refusal with the reason
    else enough evidence
        B->>O: question + products + rules (qwen2.5:3b)
        O-->>B: answer text
        B-->>U: answer + cited products (EAN, name, link)
    end
    B->>D: log query, sources, model, parameters, time
```

## Evaluation
- 24 test queries in 8 categories (`eval/queries.json`): Czech and English search, declared allergens, traces,
  missing data, nutrition limits, unanswerable questions, questions about a specific product.
- Metrics: precision@5 and MRR@5 from manual relevance labels, safety violations computed from the returned
  allergen statuses and nutrition values, refusal decisions, citation correctness, latency.
- Comparison: vector-only vs hybrid search on the same queries. Results: `eval/metrics.md`.

## Key decisions

| Decision | Reason |
|---|---|
| Backend in Java with Spring Boot and Spring AI | Required by the assignment |
| Data preparation in Python (DuckDB) | Fast analysis of an 8 GB Parquet file; the assignment lists data preparation scripts as a separate deliverable |
| Local models in Ollama: `qwen2.5:3b` for answers, `bge-m3` for embeddings | Free, reproducible, data stays local; Spring AI supports Ollama directly; `bge-m3` is multilingual (61% of products are Czech) |
| One database for products, vectors and the answer log | Allergen filters and similarity search in one SQL query; fewer moving parts |
| Exact similarity search, no approximate index | 5,888 products are searched in milliseconds; no approximation errors in the evaluation, and no lost results when filters are applied |
| Limits sent as structured fields in the request | Deterministic, repeatable filtering, as the assignment requires |
| Unknown allergen data never counts as absence | Required by the assignment; the data has many empty fields |
