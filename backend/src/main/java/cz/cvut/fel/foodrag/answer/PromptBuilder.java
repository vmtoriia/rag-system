package cz.cvut.fel.foodrag.answer;

import java.util.List;
import java.util.Map;

import cz.cvut.fel.foodrag.search.ProductHit;

/**
 * Builds the text that is sent to the language model.
 *
 * The model gets only the products found by the search, with their EAN, the checks done by the database
 * and the product text (doc_text). It is told to answer only from them and to cite every product it mentions.
 */
public final class PromptBuilder {

    /** The model writes exactly this when the products do not answer the question. */
    public static final String NO_ANSWER = "NO_ANSWER";

    public static final String SYSTEM_PROMPT = """
            You help people choose food products, including people with food allergies.
            Rules:
            1. Use only the products listed in the message. Do not use any other knowledge about products.
            2. Every product you mention must be cited with its EAN in square brackets, for example [4056489633969].
            3. The listed products were already checked by the database against the user's conditions
               (allergens and nutrition limits). The checks are shown for each product.
            4. Allergen status NOT_DECLARED means "not declared on the label". Never call a product "safe"
               or say that it "does not contain" an allergen.
            5. If the listed products do not answer the question, reply with exactly: NO_ANSWER
            6. Answer briefly, in the language of the question.
            """;

    private PromptBuilder() {
    }

    /**
     * @param question the user's question
     * @param hits     products found by the search, closest first
     * @param docTexts doc_text of each product, by EAN
     */
    public static String userMessage(String question, List<ProductHit> hits, Map<String, String> docTexts) {
        StringBuilder text = new StringBuilder("Products found in the database:\n\n");
        int number = 1;
        for (ProductHit hit : hits) {
            text.append(number++).append(") [").append(hit.ean()).append("] ").append(hit.name());
            if (hit.brands() != null && !hit.brands().isBlank()) {
                text.append(" (").append(hit.brands()).append(')');
            }
            text.append('\n');
            String checks = checks(hit);
            if (!checks.isEmpty()) {
                text.append("Checks: ").append(checks).append('\n');
            }
            text.append("Product data: ").append(docTexts.getOrDefault(hit.ean(), "")).append("\n\n");
        }
        text.append("Question: ").append(question);
        return text.toString();
    }

    /** For example "milk = NOT_DECLARED; sugars = 1.6 g/100 g". */
    static String checks(ProductHit hit) {
        StringBuilder text = new StringBuilder();
        hit.allergenStatus().forEach((allergen, status) -> append(text, allergen + " = " + status));
        hit.nutritionPer100g().forEach((nutrient, value) ->
                append(text, nutrient + " = " + (value == null ? "unknown" : value + " g/100 g")));
        return text.toString();
    }

    private static void append(StringBuilder text, String part) {
        if (!text.isEmpty()) {
            text.append("; ");
        }
        text.append(part);
    }
}
