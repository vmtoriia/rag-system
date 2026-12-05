package cz.cvut.fel.foodrag.answer;

/**
 * Why the system did not answer. Each reason is decided by code, so the evaluation can count them separately.
 */
public enum RefusalReason {

    /** No product passed the filters (allergens, nutrition limits). The model is not called. */
    NO_MATCHING_PRODUCTS,

    /** Even the most similar product is below the similarity threshold: the question is not about the products. The model is not called. */
    LOW_SIMILARITY,

    /** The model replied NO_ANSWER: the found products do not answer the question. */
    MODEL_NO_ANSWER,

    /** The model answered, but did not cite any of the found products, so the answer is not supported by the data. */
    NO_VALID_CITATION
}
