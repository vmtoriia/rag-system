package cz.cvut.fel.foodrag.answer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import cz.cvut.fel.foodrag.answer.AnswerService.Answer;
import cz.cvut.fel.foodrag.search.ProductHit;
import cz.cvut.fel.foodrag.search.Retriever;
import cz.cvut.fel.foodrag.search.SearchFilters;
import cz.cvut.fel.foodrag.search.SearchMode;
import cz.cvut.fel.foodrag.search.TracesPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

/**
 * The refusal rules of AnswerService, without a database or a real model:
 * the Retriever and the model are replaced by mocks that return prepared results.
 */
class AnswerServiceTest {

    private static final SearchFilters NO_FILTERS = new SearchFilters(List.of(), TracesPolicy.EXCLUDE, Map.of(), Map.of());

    private Retriever retriever;
    private ChatClient chatClient;
    private AnswerService service;

    @BeforeEach
    void setUp() {
        retriever = mock(Retriever.class);
        chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(chatClient);
        service = new AnswerService(retriever, builder, "test-model", 0.45);
        when(retriever.docTexts(anyList())).thenReturn(Map.of());
    }

    private void searchReturns(ProductHit... hits) {
        when(retriever.search(anyString(), anyInt(), any(), any())).thenReturn(List.of(hits));
    }

    private void modelAnswers(String text) {
        when(chatClient.prompt().system(anyString()).user(anyString()).call().content()).thenReturn(text);
    }

    private static ProductHit hit(String ean, double similarity) {
        return new ProductHit(ean, "Product " + ean, "Brand", similarity, "https://example.org/" + ean, Map.of(), Map.of());
    }

    @Test
    void noProductsMeansRefusalWithoutCallingTheModel() {
        searchReturns();
        Answer answer = service.answer("ovesný nápoj", 5, SearchMode.HYBRID, NO_FILTERS);
        assertTrue(answer.refused());
        assertEquals(RefusalReason.NO_MATCHING_PRODUCTS, answer.refusalReason());
        verify(chatClient, never()).prompt();
    }

    @Test
    void lowSimilarityMeansRefusalWithoutCallingTheModel() {
        searchReturns(hit("4304218730794", 0.34), hit("8588008231272", 0.33));
        Answer answer = service.answer("Kdo vyhrál mistrovství světa ve fotbale 2018?", 5, SearchMode.HYBRID, NO_FILTERS);
        assertTrue(answer.refused());
        assertEquals(RefusalReason.LOW_SIMILARITY, answer.refusalReason());
        assertEquals(0, answer.generationMs());
        assertEquals(2, answer.sources().size());
        verify(chatClient, never()).prompt();
    }

    @Test
    void modelSayingNoAnswerMeansRefusal() {
        searchReturns(hit("4250950118799", 0.60));
        modelAnswers("NO_ANSWER");
        Answer answer = service.answer("Je tento nápoj bezlepkový?", 5, SearchMode.HYBRID, NO_FILTERS);
        assertEquals(RefusalReason.MODEL_NO_ANSWER, answer.refusalReason());
    }

    @Test
    void answerWithOnlyMadeUpEansIsRefused() {
        searchReturns(hit("4250950118799", 0.60));
        modelAnswers("Try the oat drink [8008100200201].");
        Answer answer = service.answer("ovesný nápoj", 5, SearchMode.HYBRID, NO_FILTERS);
        assertTrue(answer.refused());
        assertEquals(RefusalReason.NO_VALID_CITATION, answer.refusalReason());
        assertEquals(List.of("8008100200201"), answer.invalidCitations());
        assertEquals("Try the oat drink [8008100200201].", answer.modelOutput());
    }

    @Test
    void answerCitingFoundProductsIsAccepted() {
        searchReturns(hit("4250950118799", 0.60), hit("4056489708995", 0.58));
        modelAnswers("Ovesné mléko [4250950118799] má 2 g cukru.");
        Answer answer = service.answer("ovesný nápoj", 5, SearchMode.HYBRID, NO_FILTERS);
        assertFalse(answer.refused());
        assertEquals(List.of("4250950118799"), answer.citedEans());
        assertEquals(List.of(), answer.invalidCitations());
    }
}
