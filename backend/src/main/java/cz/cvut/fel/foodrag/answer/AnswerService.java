package cz.cvut.fel.foodrag.answer;

import java.util.List;
import java.util.Map;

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
 */
@Service
public class AnswerService {

    private final Retriever retriever;
    private final ChatClient chatClient;
    private final String modelName;

    public AnswerService(Retriever retriever, ChatClient.Builder chatClientBuilder,
                         @Value("${spring.ai.ollama.chat.model}") String modelName) {
        this.retriever = retriever;
        this.chatClient = chatClientBuilder.build();
        this.modelName = modelName;
    }

    public Answer answer(String question, int k, SearchMode mode, SearchFilters filters) {
        long start = System.nanoTime();
        List<ProductHit> hits = retriever.search(question, k, mode, filters);
        long retrievalMs = (System.nanoTime() - start) / 1_000_000;

        // No product passed the filters: there is nothing to answer from, so the model is not called at all
        if (hits.isEmpty()) {
            return new Answer("No product in the database meets the given conditions.", true,
                    hits, modelName, retrievalMs, 0);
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

        boolean refused = text == null || text.contains(PromptBuilder.NO_ANSWER);
        if (refused) {
            text = "The found products do not answer this question.";
        }
        return new Answer(text.trim(), refused, hits, modelName, retrievalMs, generationMs);
    }

    /**
     * text: the answer, or the reason of a refusal.
     * sources: all products the answer was generated from (also when the model forgets to mention some).
     */
    public record Answer(String text, boolean refused, List<ProductHit> sources, String model,
                         long retrievalMs, long generationMs) {
    }
}
