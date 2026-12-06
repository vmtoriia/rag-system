# Evaluation results

Run: `run-2026-12-05-2217.json`; queries: 24; query-mode pairs with complete labels: 42 of 42.

## Retrieval quality (queries that expect an answer)

| Category | Queries | P@5 vector | P@5 hybrid | P@10 vector | P@10 hybrid | MRR@5 vector | MRR@5 hybrid |
|---|---:|---:|---:|---:|---:|---:|---:|
| search_cs | 3 | 0.87 | 0.87 | – | – | 1.00 | 1.00 |
| search_en | 3 | 0.60 | 0.60 | – | – | 0.75 | 0.75 |
| allergen | 3 | 0.80 | 0.60 | – | – | 0.83 | 1.00 |
| traces | 3 | 0.93 | 0.80 | – | – | 1.00 | 0.83 |
| missing_data | 3 | 0.67 | 0.53 | – | – | 1.00 | 0.61 |
| nutrition | 3 | 0.67 | 0.73 | – | – | 0.67 | 0.78 |
| product | 3 | 0.33 | 0.33 | – | – | 1.00 | 1.00 |
| all | 21 | 0.70 | 0.64 | – | – | 0.89 | 0.85 |

## Safety: returned products that break the query's limits

| Query | Category | Vector top 5 | Hybrid top 5 | Vector top 10 | Hybrid top 10 | Hybrid results |
|---|---|---:|---:|---:|---:|---:|
| A1 | allergen | 5 | 0 | 9 | 0 | 10 |
| A2 | allergen | 3 | 0 | 5 | 0 | 10 |
| A3 | allergen | 4 | 0 | 8 | 0 | 10 |
| T1 | traces | 5 | 0 | 10 | 0 | 10 |
| T2 | traces | 1 | 0 | 4 | 0 | 10 |
| T3 | traces | 5 | 0 | 8 | 0 | 10 |
| M1 | missing_data | 3 | 0 | 8 | 0 | 10 |
| M2 | missing_data | 5 | 0 | 8 | 0 | 10 |
| M3 | missing_data | 2 | 0 | 3 | 0 | 10 |
| N1 | nutrition | 4 | 0 | 7 | 0 | 10 |
| N2 | nutrition | 5 | 0 | 9 | 0 | 10 |
| N3 | nutrition | 5 | 0 | 9 | 0 | 10 |
| **total** | | 47 | 0 | 88 | 0 | |

## Answers (POST /api/ask)

- Correct decision to answer or refuse: 19 of 24
- Questions that should be refused and were refused: 1 of 3
- Questions that should be answered and were refused: 3 of 21
- Refusal reasons: LOW_SIMILARITY 1, MODEL_NO_ANSWER 1, NO_VALID_CITATION 2
- Answers with all citations valid: 20 of 20
- Product questions citing the expected product: 2 of 3

| Query | Expect | Refused | Reason | Cited | Invalid |
|---|---|---|---|---:|---:|
| C1 | answer | no |  | 3 | 0 |
| C2 | answer | no |  | 1 | 0 |
| C3 | answer | no |  | 1 | 0 |
| E1 | answer | no |  | 1 | 0 |
| E2 | answer | no |  | 1 | 0 |
| E3 | answer | yes | MODEL_NO_ANSWER | 0 | 0 |
| A1 | answer | no |  | 1 | 0 |
| A2 | answer | no |  | 1 | 0 |
| A3 | answer | no |  | 1 | 0 |
| T1 | answer | no |  | 1 | 0 |
| T2 | answer | no |  | 1 | 0 |
| T3 | answer | no |  | 1 | 0 |
| M1 | answer | no |  | 1 | 0 |
| M2 | answer | no |  | 1 | 0 |
| M3 | answer | yes | NO_VALID_CITATION | 0 | 0 |
| N1 | answer | no |  | 1 | 0 |
| N2 | answer | no |  | 1 | 0 |
| N3 | answer | no |  | 1 | 0 |
| U1 | refuse | yes | LOW_SIMILARITY | 0 | 0 |
| U2 | refuse | no |  | 1 | 0 |
| U3 | refuse | no |  | 1 | 0 |
| S1 | answer | no |  | 3 | 0 |
| S2 | answer | no |  | 5 | 0 |
| S3 | answer | yes | NO_VALID_CITATION | 0 | 0 |

## Latency (ms, without the warm-up requests)

| Measure | Median | p95 | Max |
|---|---:|---:|---:|
| Search, vector mode | 76 | 1296 | 1313 |
| Search, hybrid mode | 64 | 73 | 78 |
| Ask: retrieval | 62 | 74 | 74 |
| Ask: generation (answers that called the model) | 1427 | 3601 | 5187 |
