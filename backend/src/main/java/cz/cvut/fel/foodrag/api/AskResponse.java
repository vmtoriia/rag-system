package cz.cvut.fel.foodrag.api;

import java.util.List;

import cz.cvut.fel.foodrag.search.ProductHit;
import cz.cvut.fel.foodrag.search.SearchFilters;
import cz.cvut.fel.foodrag.search.SearchMode;

/**
 * Answer of POST /api/ask.
 * answer: the text written by the language model (with EANs in square brackets), or the reason of a refusal.
 * refused: true when the system did not answer (no product passed the filters, or the products did not answer the question).
 * sources: the products the answer was generated from, each with its EAN and Open Food Facts link.
 */
public record AskResponse(String question, SearchMode mode, SearchFilters filters,
                          String answer, boolean refused, String model,
                          long retrievalMs, long generationMs, List<ProductHit> sources) {
}
