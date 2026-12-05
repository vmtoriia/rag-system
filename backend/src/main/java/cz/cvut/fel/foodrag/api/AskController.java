package cz.cvut.fel.foodrag.api;

import cz.cvut.fel.foodrag.answer.AnswerService;
import cz.cvut.fel.foodrag.answer.AnswerService.Answer;
import cz.cvut.fel.foodrag.log.AskLogRepository;
import cz.cvut.fel.foodrag.search.SearchFilters;
import cz.cvut.fel.foodrag.search.SearchMode;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * POST /api/ask: answers a question in natural language, citing the products it used.
 * Takes the same body as POST /api/search. Every answer is written to the provenance log (table ask_log).
 */
@RestController
public class AskController {

    private final AnswerService answerService;
    private final AskLogRepository askLog;

    public AskController(AnswerService answerService, AskLogRepository askLog) {
        this.answerService = answerService;
        this.askLog = askLog;
    }

    @PostMapping("/api/ask")
    public AskResponse ask(@Valid @RequestBody SearchRequest request) {
        SearchFilters filters;
        try {
            filters = request.filters();
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        SearchMode mode = request.modeOrDefault();
        int k = request.kOrDefault();
        Answer answer = answerService.answer(request.question(), k, mode, filters);
        Long logId = askLog.save(request.question(), mode, k, filters, answer);
        return new AskResponse(logId, request.question(), mode, filters,
                answer.text(), answer.refused(), answer.refusalReason(),
                answer.citedEans(), answer.invalidCitations(),
                answer.model(), answer.retrievalMs(), answer.generationMs(), answer.sources());
    }
}
