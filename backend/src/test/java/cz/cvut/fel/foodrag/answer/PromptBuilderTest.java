package cz.cvut.fel.foodrag.answer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import cz.cvut.fel.foodrag.search.AllergenStatus;
import cz.cvut.fel.foodrag.search.ProductHit;
import org.junit.jupiter.api.Test;

/**
 * The prompt must contain every found product with its EAN, the database checks and the question.
 */
class PromptBuilderTest {

    private static ProductHit hit(String ean, String name, Double sugars) {
        Map<String, Double> nutrition = new LinkedHashMap<>();
        nutrition.put("sugars", sugars);
        return new ProductHit(ean, name, "Vemondo", 0.65, "https://world.openfoodfacts.org/product/" + ean,
                Map.of("milk", AllergenStatus.NOT_DECLARED), nutrition);
    }

    @Test
    void everyProductIsListedWithItsEan() {
        String message = PromptBuilder.userMessage("Oat drink with little sugar?",
                List.of(hit("4056489633969", "Ovesné barista mléko", 1.6), hit("4056489708995", "Ovesné mléko", 1.2)),
                Map.of("4056489633969", "Oat drink text", "4056489708995", "Another text"));
        assertTrue(message.contains("[4056489633969] Ovesné barista mléko (Vemondo)"));
        assertTrue(message.contains("[4056489708995] Ovesné mléko (Vemondo)"));
        assertTrue(message.contains("Product data: Oat drink text"));
        assertTrue(message.endsWith("Question: Oat drink with little sugar?"));
    }

    @Test
    void checksShowAllergenStatusAndNutrition() {
        assertEquals("milk = NOT_DECLARED; sugars = 1.6 g/100 g",
                PromptBuilder.checks(hit("1", "A", 1.6)));
    }

    @Test
    void missingNutritionValueIsShownAsUnknown() {
        assertEquals("milk = NOT_DECLARED; sugars = unknown",
                PromptBuilder.checks(hit("1", "A", null)));
    }
}
