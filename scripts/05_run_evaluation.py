"""Step 5: run the evaluation queries against the running backend.

For every query in eval/queries.json:
  - POST /api/search in VECTOR mode and in HYBRID mode (top 10 products each),
  - POST /api/ask (HYBRID, top 5 products, answer from the language model).

Writes:
  - eval/results/run-<date>.json : everything the API returned, for the metrics script
  - eval/labels.csv               : the pooled products of both modes, for manual relevance labels
                                    (separator ";" so that Excel with Czech settings opens it in columns).
                                    Existing labels are kept; only new rows are added.

Run (the backend must be running on port 8081):
  python scripts/05_run_evaluation.py
"""
import argparse
import csv
import json
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

ap = argparse.ArgumentParser()
ap.add_argument("--api", default="http://localhost:8081")
ap.add_argument("--queries", default="eval/queries.json")
ap.add_argument("--out", default="eval/results")
ap.add_argument("--labels", default="eval/labels.csv")
ap.add_argument("--k", type=int, default=10, help="products per search mode")
ap.add_argument("--pool", type=int, default=5,
                help="how many top products of each mode go to the labels file (5 is enough for P@5 and MRR@5)")
args = ap.parse_args()

FILTER_FIELDS = ["excludeAllergens", "tracesPolicy", "maxPer100g", "minPer100g"]
LABEL_COLUMNS = ["query_id", "question", "ean", "name", "brands", "url", "relevant"]


def post(path, body):
    request = urllib.request.Request(
        args.api + path,
        data=json.dumps(body, ensure_ascii=False).encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST")
    start = time.perf_counter()
    with urllib.request.urlopen(request, timeout=600) as response:
        data = json.loads(response.read().decode("utf-8"))
    data["clientMs"] = round((time.perf_counter() - start) * 1000)
    return data


def request_body(query, mode, k):
    body = {"question": query["question"], "mode": mode, "k": k}
    body.update({field: query[field] for field in FILTER_FIELDS if field in query})
    return body


queries = json.loads(Path(args.queries).read_text(encoding="utf-8"))

# The first requests after a start load the models into memory; they are not measured
print("Warm-up ...")
try:
    post("/api/search", {"question": "warm-up", "mode": "VECTOR", "k": 1})
except urllib.error.URLError as error:
    sys.exit(f"The backend does not answer at {args.api} ({error.reason}).\n"
             "Start Docker Desktop and the backend (in backend: mvnw spring-boot:run), then run this script again.")
post("/api/ask", {"question": "ovesný nápoj"})

results = []
for query in queries:
    print(f"{query['id']}: {query['question']}")
    vector = post("/api/search", request_body(query, "VECTOR", args.k))
    hybrid = post("/api/search", request_body(query, "HYBRID", args.k))
    ask = post("/api/ask", request_body(query, "HYBRID", 5))
    results.append({"query": query, "vector": vector, "hybrid": hybrid, "ask": ask})
    print(f"   answer: {'REFUSED (' + str(ask['refusalReason']) + ')' if ask['refused'] else ask['answer'][:90]}")

out_dir = Path(args.out)
out_dir.mkdir(parents=True, exist_ok=True)
out_file = out_dir / f"run-{datetime.now():%Y-%m-%d-%H%M}.json"
out_file.write_text(json.dumps({"api": args.api, "k": args.k, "results": results},
                               ensure_ascii=False, indent=1), encoding="utf-8")
print(f"Results: {out_file}")

# Pool of products to label: the union of both modes' top products, in a fixed order that does not show the mode
labels_file = Path(args.labels)
existing = {}
if labels_file.exists():
    with labels_file.open(encoding="utf-8-sig", newline="") as f:
        for row in csv.DictReader(f, delimiter=";"):
            existing[(row["query_id"], row["ean"])] = row

rows = []
for result in results:
    query = result["query"]
    if query["expect"] == "refuse":
        continue
    pooled = {p["ean"]: p for mode in ("vector", "hybrid") for p in result[mode]["products"][:args.pool]}
    for ean in sorted(pooled):
        product = pooled[ean]
        key = (query["id"], ean)
        rows.append(existing.get(key) or {
            "query_id": query["id"], "question": query["question"], "ean": ean,
            "name": product["name"], "brands": product["brands"] or "", "url": product["url"], "relevant": ""})

with labels_file.open("w", encoding="utf-8-sig", newline="") as f:
    writer = csv.DictWriter(f, fieldnames=LABEL_COLUMNS, delimiter=";")
    writer.writeheader()
    writer.writerows(rows)
unlabelled = sum(1 for row in rows if row["relevant"].strip() == "")
print(f"Labels: {labels_file} ({len(rows)} products, {unlabelled} still to label)")
