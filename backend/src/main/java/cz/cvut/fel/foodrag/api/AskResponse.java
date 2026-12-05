package cz.cvut.fel.foodrag.api;

import java.util.List;

import cz.cvut.fel.foodrag.answer.RefusalReason;
import cz.cvut.fel.foodrag.search.ProductHit;
import cz.cvut.fel.foodrag.search.SearchFilters;
import cz.cvut.fel.foodrag.search.SearchMode;

/**
 * Answer of POST /api/ask.
 * logId: id of the row in the provenance log (table ask_log); null if the row could not be written.
 * answer: the text written by the language model (with EANs in square brackets), or the reason of a refusal.
 * refused / refusalReason: whether and why the system did not answer (refusalReason is null when it answered).
 * citedEans: products the answer cites; invalidCitations: EANs the model cited that were not among the sources.
 * sources: the products the answer was generated from, each with its EAN and Open Food Facts link.
 */
public record AskResponse(Long logId, String question, SearchMode mode, SearchFilters filters,
                          String answer, boolean refused, RefusalReason refusalReason,
                          List<String> citedEans, List<String> invalidCitations,
                          String model, long retrievalMs, long generationMs, List<ProductHit> sources) {
}
