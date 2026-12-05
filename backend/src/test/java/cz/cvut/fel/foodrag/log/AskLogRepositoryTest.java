package cz.cvut.fel.foodrag.log;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The lists of a log row are sent to PostgreSQL as array literals.
 */
class AskLogRepositoryTest {

    @Test
    void textArrayLiteral() {
        assertEquals("{4250950118799,4056489708995}", AskLogRepository.textArray(List.of("4250950118799", "4056489708995")));
    }

    @Test
    void emptyListGivesEmptyArray() {
        assertEquals("{}", AskLogRepository.textArray(List.of()));
    }

    @Test
    void doubleArrayLiteral() {
        assertEquals("{0.605,0.6}", AskLogRepository.doubleArray(List.of(0.605, 0.6)));
    }
}
