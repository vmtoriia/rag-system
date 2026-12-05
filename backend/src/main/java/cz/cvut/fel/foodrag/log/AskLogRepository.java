package cz.cvut.fel.foodrag.log;

import java.util.List;

import cz.cvut.fel.foodrag.answer.AnswerService.Answer;
import cz.cvut.fel.foodrag.search.ProductHit;
import cz.cvut.fel.foodrag.search.SearchFilters;
import cz.cvut.fel.foodrag.search.SearchMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Provenance log: one row in the table ask_log for every answer of POST /api/ask.
 * A row records what was asked, with which filters, which products were used, which models and settings
 * produced the answer, what the model wrote, whether the system refused and why, and how long it took.
 *
 * If writing the row fails, the user still gets the answer; the failure is reported in the application log.
 */
@Repository
public class AskLogRepository {

    private static final Logger LOG = LoggerFactory.getLogger(AskLogRepository.class);

    static final String CREATE_TABLE = """
            CREATE TABLE IF NOT EXISTS ask_log (
                id                bigserial PRIMARY KEY,
                created_at        timestamptz NOT NULL DEFAULT now(),
                question          text NOT NULL,
                mode              text NOT NULL,
                k                 integer NOT NULL,
                exclude_allergens text[] NOT NULL,
                traces_policy     text NOT NULL,
                max_per_100g      text NOT NULL,
                min_per_100g      text NOT NULL,
                embedding_model   text NOT NULL,
                chat_model        text NOT NULL,
                temperature       double precision NOT NULL,
                num_ctx           integer NOT NULL,
                min_similarity    double precision NOT NULL,
                retrieved_eans    text[] NOT NULL,
                similarities      double precision[] NOT NULL,
                answer            text NOT NULL,
                model_output      text,
                refused           boolean NOT NULL,
                refusal_reason    text,
                cited_eans        text[] NOT NULL,
                invalid_citations text[] NOT NULL,
                retrieval_ms      bigint NOT NULL,
                generation_ms     bigint NOT NULL
            )""";

    // Added after the first version of the table; keeps tables created by that version working
    static final String ADD_MODEL_OUTPUT = "ALTER TABLE ask_log ADD COLUMN IF NOT EXISTS model_output text";

    private static final String INSERT = """
            INSERT INTO ask_log (question, mode, k, exclude_allergens, traces_policy, max_per_100g, min_per_100g,
                                 embedding_model, chat_model, temperature, num_ctx, min_similarity,
                                 retrieved_eans, similarities, answer, model_output, refused, refusal_reason,
                                 cited_eans, invalid_citations, retrieval_ms, generation_ms)
            VALUES (?, ?, ?, ?::text[], ?, ?, ?,
                    ?, ?, ?, ?, ?,
                    ?::text[], ?::double precision[], ?, ?, ?, ?,
                    ?::text[], ?::text[], ?, ?)
            RETURNING id""";

    private final JdbcTemplate jdbc;
    private final String embeddingModel;
    private final String chatModel;
    private final double temperature;
    private final int numCtx;
    private final double minSimilarity;

    // The table is created on the first write, so the application also starts when the database is not running yet
    private volatile boolean tableReady;

    public AskLogRepository(JdbcTemplate jdbc,
                            @Value("${spring.ai.ollama.embedding.model}") String embeddingModel,
                            @Value("${spring.ai.ollama.chat.model}") String chatModel,
                            @Value("${spring.ai.ollama.chat.temperature}") double temperature,
                            @Value("${spring.ai.ollama.chat.num-ctx}") int numCtx,
                            @Value("${foodrag.answer.min-similarity}") double minSimilarity) {
        this.jdbc = jdbc;
        this.embeddingModel = embeddingModel;
        this.chatModel = chatModel;
        this.temperature = temperature;
        this.numCtx = numCtx;
        this.minSimilarity = minSimilarity;
    }

    /** Writes one row and returns its id, or null when the row could not be written. */
    public Long save(String question, SearchMode mode, int k, SearchFilters filters, Answer answer) {
        try {
            if (!tableReady) {
                jdbc.execute(CREATE_TABLE);
                jdbc.execute(ADD_MODEL_OUTPUT);
                tableReady = true;
            }
            List<ProductHit> sources = answer.sources();
            return jdbc.queryForObject(INSERT, Long.class,
                    question, mode.name(), k,
                    textArray(filters.excludeAllergenTags()), filters.tracesPolicy().name(),
                    filters.maxPer100g().toString(), filters.minPer100g().toString(),
                    embeddingModel, chatModel, temperature, numCtx, minSimilarity,
                    textArray(sources.stream().map(ProductHit::ean).toList()),
                    doubleArray(sources.stream().map(ProductHit::similarity).toList()),
                    answer.text(), answer.modelOutput(), answer.refused(),
                    answer.refusalReason() == null ? null : answer.refusalReason().name(),
                    textArray(answer.citedEans()), textArray(answer.invalidCitations()),
                    answer.retrievalMs(), answer.generationMs());
        } catch (DataAccessException e) {
            LOG.warn("The answer could not be written to ask_log: {}", e.getMessage());
            return null;
        }
    }

    /** PostgreSQL reads a text array written as {a,b}. The values here are EANs and allergen tags: no commas or quotes. */
    static String textArray(List<String> values) {
        return "{" + String.join(",", values) + "}";
    }

    /** For example [0.65, 0.6] -> "{0.65,0.6}". */
    static String doubleArray(List<Double> values) {
        return "{" + String.join(",", values.stream().map(String::valueOf).toList()) + "}";
    }
}
