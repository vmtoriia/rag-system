package cz.cvut.fel.foodrag.answer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import cz.cvut.fel.foodrag.answer.CitationChecker.Citations;
import org.junit.jupiter.api.Test;

/**
 * The cases come from real answers of qwen2.5:3b during testing.
 */
class CitationCheckerTest {

    private static final List<String> SOURCES = List.of("4250950118799", "4056489708995", "4056489156192");

    @Test
    void citedSourceIsValid() {
        Citations citations = CitationChecker.check(
                "Ovesné mléko [4250950118799] a Ovesné mléko [4056489708995] mají nejvýše 3 g cukru.", SOURCES);
        assertEquals(List.of("4250950118799", "4056489708995"), citations.valid());
        assertEquals(List.of(), citations.invalid());
    }

    @Test
    void letterInsideBracketsIsIgnored() {
        Citations citations = CitationChecker.check("[N4056489156192] Hořká čokoláda", SOURCES);
        assertEquals(List.of("4056489156192"), citations.valid());
    }

    @Test
    void eanThatIsNotAmongSourcesIsInvalid() {
        Citations citations = CitationChecker.check("Try [8008100200201] instead.", SOURCES);
        assertEquals(List.of(), citations.valid());
        assertEquals(List.of("8008100200201"), citations.invalid());
    }

    @Test
    void severalEansInOneBracket() {
        Citations citations = CitationChecker.check("Both [4250950118799, 4056489708995] fit.", SOURCES);
        assertEquals(List.of("4250950118799", "4056489708995"), citations.valid());
    }

    @Test
    void shortNumbersAndTextWithoutBracketsAreNotCitations() {
        Citations citations = CitationChecker.check("See [1]. The product 4250950118799 has 2 g sugar.", SOURCES);
        assertEquals(List.of(), citations.valid());
        assertEquals(List.of(), citations.invalid());
    }
}
