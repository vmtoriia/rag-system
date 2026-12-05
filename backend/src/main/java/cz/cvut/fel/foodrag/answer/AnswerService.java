package cz.cvut.fel.foodrag.answer;

import java.util.List;
import java.util.Map;

import cz.cvut.fel.foodrag.answer.CitationChecker.Citations;
import cz.cvut.fel.foodrag.search.ProductHit;
import cz.cvut.fel.foodrag.search.Retriever;
import cz.cvut.fel.foodrag.search.SearchFilters;
import cz.cvut.fel.foodrag.search.SearchMode;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Answers a question in three steps (retrieval-augmented generation):
 * 1. retrieve: the Retriever finds the products (with the filters, in HYBRID mode),
 * 2. augment: PromptBuilder puts the found products into the prompt,
 * 3. generate: the language model (Ollama) writes the answer from them.
 *
 * Four checks in code decide when the system refuses instead of answering (see RefusalReason).
 * Two of them run before the model is called, so an off-topic question never reaches the model.
 */
@Service
public class AnswerService {

    private final Retriever retriever;
    private final ChatClient chatClient;
    private final String modelName;
    private final double minSimilarity;

    public AnswerService(Retriever retriever, ChatClient.Builder chatClientBuilder,
                         @Value("${spring.ai.ollama.chat.model}") String modelName,
                         @Value("${foodrag.answer.min-similarity}") double minSimilarity) {
        this.retriever = retriever;
        this.chatClient = chatClientBuilder.build();
        this.modelName = modelName;
        this.minSimilarity = minSimilarity;
    }

    public Answer answer(String question, int k, SearchMode mode, SearchFilters filters) {
        long start = System.nanoTime();
        List<ProductHit> hits = retriever.search(question, k, mode, filters);
        long retrievalMs = (System.nanoTime() - start) / 1_000_000;

        // Check 1: no product passed the filters, so there is nothing to answer from
        if (hits.isEmpty()) {
            return refusal(RefusalReason.NO_MATCHING_PRODUCTS,
                    "No product in the database meets the given conditions.", null, hits, retrievalMs, 0);
        }

        // Check 2 (grounding guard): the products are sorted from the most similar, so if even the first one
        // is below the threshold, none of them is about the question
        if (hits.get(0).similarity() < minSimilarity) {
            return refusal(RefusalReason.LOW_SIMILARITY,
                    "The database contains no products related to this question.", null, hits, retrievalMs, 0);
        }

        Map<String, String> docTexts = retriever.docTexts(hits.stream().map(ProductHit::ean).toList());
        String userMessage = PromptBuilder.userMessage(question, hits, docTexts);

        start = System.nanoTime();
        String text = chatClient.prompt()
                .system(PromptBuilder.SYSTEM_PROMPT)
                .user(userMessage)
                .call()
                .content();
        long generationMs = (System.nanoTime() - start) / 1_000_000;

        // Check 3: the model itself says that the products do not answer the question
        if (text == null || text.contains(PromptBuilder.NO_ANSWER)) {
            return refusal(RefusalReason.MODEL_NO_ANSWER,
                    "The found products do not answer this question.", text, hits, retrievalMs, generationMs);
        }

        // Check 4: every answer must cite at least one of the found products; made-up EANs are reported
        Citations citations = CitationChecker.check(text, hits.stream().map(ProductHit::ean).toList());
        if (citations.valid().isEmpty()) {
            return new Answer("The answer could not be linked to any of the found products, so it is not shown.",
                    true, RefusalReason.NO_VALID_CITATION, citations.valid(), citations.invalid(),
                    text, hits, modelName, retrievalMs, generationMs);
        }

        return new Answer(text.trim(), false, null, citations.valid(), citations.invalid(),
                text, hits, modelName, retrievalMs, generationMs);
    }

    private Answer refusal(RefusalReason reason, String text, String modelOutput, List<ProductHit> hits,
                           long retrievalMs, long generationMs) {
        return new Answer(text, true, reason, List.of(), List.of(), modelOutput, hits, modelName,
                retrievalMs, generationMs);
    }

    /**
     * text: the answer, or the reason of a refusal in words.
     * refusalReason: null when the system answered.
     * citedEans: EANs the answer cites that are among the sources.
     * invalidCitations: EANs the answer cites that are not among the sources (the model made them up or mistyped them).
     * modelOutput: the text exactly as the model wrote it, also when it was refused; null when the model was not called.
     * sources: all products the answer was generated from (also when the model forgets to mention some).
     */
    public record Answer(String text, boolean refused, RefusalReason refusalReason,
                         List<String> citedEans, List<String> invalidCitations, String modelOutput,
                         List<ProductHit> sources, String model, long retrievalMs, long generationMs) {
    }
}
