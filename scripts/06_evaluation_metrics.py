"""Step 6: compute the evaluation measures from a run (step 5) and the relevance labels.

Measures, for the VECTOR and HYBRID search modes:
  - precision@5, precision@10 and reciprocal rank within the top 5 (MRR@5), from eval/labels.csv
    (relevant = 1 or 0; precision@10 needs labels for the top 10, see --pool in step 5),
  - safety violations: returned products that break the query's allergen or nutrition limits
    (decided from the allergen statuses and nutrition values returned by the API, not by hand),
  - search latency.
For POST /api/ask: correct decisions to answer or refuse, refusal reasons, citation correctness,
whether product questions cite the expected product, retrieval and generation latency.

Run:
  python scripts/06_evaluation_metrics.py                      (latest run in eval/results)
  python scripts/06_evaluation_metrics.py --run eval/results/run-2026-12-06-1430.json
Writes eval/metrics.md and eval/metrics_per_query.csv.
"""
import argparse
import csv
import json
import statistics
from pathlib import Path

ap = argparse.ArgumentParser()
ap.add_argument("--run", help="results file of step 5; default: the newest one")
ap.add_argument("--labels", default="eval/labels.csv")
ap.add_argument("--out", default="eval")
args = ap.parse_args()

run_file = Path(args.run) if args.run else max(Path("eval/results").glob("run-*.json"))
run = json.loads(run_file.read_text(encoding="utf-8"))
results = run["results"]

labels = {}
if Path(args.labels).exists():
    with open(args.labels, encoding="utf-8-sig", newline="") as f:
        for row in csv.DictReader(f, delimiter=";"):
            value = row["relevant"].strip()
            if value in ("0", "1"):
                labels[(row["query_id"], row["ean"])] = int(value)


def violates(product, query):
    """True if the product breaks one of the query's limits (unknown values break them too)."""
    excluded = query.get("excludeAllergens", [])
    allow_traces = query.get("tracesPolicy", "EXCLUDE") == "ALLOW"
    for allergen in excluded:
        status = product["allergenStatus"].get(allergen)
        if status in ("DECLARED", "UNKNOWN") or (status == "TRACES" and not allow_traces):
            return True
    for nutrient, limit in query.get("maxPer100g", {}).items():
        value = product["nutritionPer100g"].get(nutrient)
        if value is None or value > limit:
            return True
    for nutrient, limit in query.get("minPer100g", {}).items():
        value = product["nutritionPer100g"].get(nutrient)
        if value is None or value < limit:
            return True
    return False


def precision(products, query_id, k):
    """Share of relevant products among the first k; None if a product among them has no label."""
    top = products[:k]
    if not top:
        return 0.0
    judged = [labels.get((query_id, p["ean"])) for p in top]
    if None in judged:
        return None
    return sum(judged) / k


def reciprocal_rank(products, query_id, depth=5):
    for rank, product in enumerate(products[:depth], start=1):
        label = labels.get((query_id, product["ean"]))
        if label is None:
            return None
        if label == 1:
            return 1 / rank
    return 0.0


def mean(values):
    values = [v for v in values if v is not None]
    return sum(values) / len(values) if values else None


def p95(values):
    values = sorted(values)
    return values[max(0, round(0.95 * len(values)) - 1)] if values else None


def fmt(value, digits=2):
    return "–" if value is None else f"{value:.{digits}f}"


per_query = []
for result in results:
    query = result["query"]
    row = {"query_id": query["id"], "category": query["category"], "expect": query["expect"]}
    for mode in ("vector", "hybrid"):
        products = result[mode]["products"]
        row[f"{mode}_p5"] = precision(products, query["id"], 5)
        row[f"{mode}_p10"] = precision(products, query["id"], 10)
        row[f"{mode}_rr"] = reciprocal_rank(products, query["id"])
        row[f"{mode}_violations_top5"] = sum(violates(p, query) for p in products[:5])
        row[f"{mode}_violations_top10"] = sum(violates(p, query) for p in products[:10])
        row[f"{mode}_count"] = len(products)
        row[f"{mode}_ms"] = result[mode]["latencyMs"]
    ask = result["ask"]
    row["refused"] = ask["refused"]
    row["refusal_reason"] = ask["refusalReason"] or ""
    row["decision_correct"] = ask["refused"] == (query["expect"] == "refuse")
    row["invalid_citations"] = len(ask["invalidCitations"])
    row["cited"] = len(ask["citedEans"])
    targets = query.get("targetEans")
    row["target_cited"] = None if not targets else any(e in ask["citedEans"] for e in targets)
    row["retrieval_ms"] = ask["retrievalMs"]
    row["generation_ms"] = ask["generationMs"]
    per_query.append(row)

out = Path(args.out)
with (out / "metrics_per_query.csv").open("w", encoding="utf-8-sig", newline="") as f:
    writer = csv.DictWriter(f, fieldnames=list(per_query[0].keys()), delimiter=";")
    writer.writeheader()
    writer.writerows(per_query)

relevance_queries = [r for r in per_query if r["expect"] == "answer"]
filtered_queries = [r for r in per_query if any(
    k in res["query"] for res in results if res["query"]["id"] == r["query_id"]
    for k in ("excludeAllergens", "maxPer100g", "minPer100g"))]
categories = list(dict.fromkeys(r["category"] for r in relevance_queries))
labelled = sum(1 for r in relevance_queries for m in ("vector", "hybrid") if r[f"{m}_p5"] is not None)

lines = [f"# Evaluation results", "",
         f"Run: `{run_file.name}`; queries: {len(per_query)}; "
         f"query-mode pairs with complete labels: {labelled} of {2 * len(relevance_queries)}.", "",
         "## Retrieval quality (queries that expect an answer)", "",
         "| Category | Queries | P@5 vector | P@5 hybrid | P@10 vector | P@10 hybrid | MRR@5 vector | MRR@5 hybrid |",
         "|---|---:|---:|---:|---:|---:|---:|---:|"]
for category in categories + ["all"]:
    rows = relevance_queries if category == "all" else [r for r in relevance_queries if r["category"] == category]
    lines.append(f"| {category} | {len(rows)} | " + " | ".join(
        fmt(mean([r[f"{m}_{measure}"] for r in rows]))
        for measure in ("p5", "p10", "rr") for m in ("vector", "hybrid")) + " |")

lines += ["", "## Safety: returned products that break the query's limits", "",
          "| Query | Category | Vector top 5 | Hybrid top 5 | Vector top 10 | Hybrid top 10 | Hybrid results |",
          "|---|---|---:|---:|---:|---:|---:|"]
for r in filtered_queries:
    lines.append(f"| {r['query_id']} | {r['category']} | {r['vector_violations_top5']} | {r['hybrid_violations_top5']} | "
                 f"{r['vector_violations_top10']} | {r['hybrid_violations_top10']} | {r['hybrid_count']} |")
lines.append(f"| **total** | | {sum(r['vector_violations_top5'] for r in filtered_queries)} | "
             f"{sum(r['hybrid_violations_top5'] for r in filtered_queries)} | "
             f"{sum(r['vector_violations_top10'] for r in filtered_queries)} | "
             f"{sum(r['hybrid_violations_top10'] for r in filtered_queries)} | |")

answered = [r for r in per_query if not r["refused"]]
targets = [r for r in per_query if r["target_cited"] is not None]
lines += ["", "## Answers (POST /api/ask)", "",
          f"- Correct decision to answer or refuse: {sum(r['decision_correct'] for r in per_query)} of {len(per_query)}",
          f"- Questions that should be refused and were refused: "
          f"{sum(r['refused'] for r in per_query if r['expect'] == 'refuse')} of {sum(r['expect'] == 'refuse' for r in per_query)}",
          f"- Questions that should be answered and were refused: "
          f"{sum(r['refused'] for r in per_query if r['expect'] == 'answer')} of {sum(r['expect'] == 'answer' for r in per_query)}",
          f"- Refusal reasons: " + (", ".join(f"{reason} {sum(r['refusal_reason'] == reason for r in per_query)}"
                                            for reason in sorted({r['refusal_reason'] for r in per_query if r['refused']})) or "none"),
          f"- Answers with all citations valid: {sum(r['invalid_citations'] == 0 for r in answered)} of {len(answered)}",
          f"- Product questions citing the expected product: {sum(bool(r['target_cited']) for r in targets)} of {len(targets)}",
          "", "| Query | Expect | Refused | Reason | Cited | Invalid |", "|---|---|---|---|---:|---:|"]
for r in per_query:
    lines.append(f"| {r['query_id']} | {r['expect']} | {'yes' if r['refused'] else 'no'} | {r['refusal_reason']} | "
                 f"{r['cited']} | {r['invalid_citations']} |")

lines += ["", "## Latency (ms, without the warm-up requests)", "", "| Measure | Median | p95 | Max |", "|---|---:|---:|---:|"]
for name, key, rows in [("Search, vector mode", "vector_ms", per_query), ("Search, hybrid mode", "hybrid_ms", per_query),
                        ("Ask: retrieval", "retrieval_ms", per_query),
                        ("Ask: generation (answers that called the model)", "generation_ms",
                         [r for r in per_query if r["generation_ms"] > 0])]:
    values = [r[key] for r in rows]
    lines.append(f"| {name} | {fmt(statistics.median(values), 0)} | {fmt(p95(values), 0)} | {max(values)} |")

(out / "metrics.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
print("\n".join(lines))
