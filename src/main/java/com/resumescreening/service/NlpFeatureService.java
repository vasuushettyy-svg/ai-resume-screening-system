package com.resumescreening.service;

import opennlp.tools.tokenize.SimpleTokenizer;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * NLP feature extraction service powered by Apache OpenNLP.
 * Provides tokenization, stop-word filtering, TF-IDF vectorization,
 * and cosine similarity computation.
 */
@Service
public class NlpFeatureService {

    private static final Set<String> STOP_WORDS = Set.of(
            "a", "an", "and", "are", "as", "at", "be", "by", "for", "from", "has", "he",
            "in", "is", "it", "its", "of", "on", "or", "that", "the", "to", "was", "were",
            "will", "with", "you", "your", "this", "these", "those", "we", "our", "they",
            "their", "have", "had", "can", "could", "should", "would", "may", "might",
            "must", "using", "used", "use", "work", "working", "also", "well", "such",
            "into", "over", "under", "about", "through", "between", "both", "each", "more",
            "most", "other", "some", "any", "all", "not", "no", "but", "if", "while"
    );

    private final SimpleTokenizer tokenizer = SimpleTokenizer.INSTANCE;

    /**
     * Tokenizes text using Apache OpenNLP SimpleTokenizer, normalizes case,
     * and filters punctuation and stop words.
     */
    public List<String> tokenizeAndClean(String text) {
        if (text == null || text.isBlank()) {
            return Collections.emptyList();
        }
        String[] rawTokens = tokenizer.tokenize(text.toLowerCase(Locale.ROOT));
        List<String> cleaned = new ArrayList<>();
        for (String token : rawTokens) {
            String stripped = token.replaceAll("^[^a-z0-9+#]+|[^a-z0-9+#]+$", "");
            if (stripped.length() >= 2 && !STOP_WORDS.contains(stripped) && !stripped.matches("^\\d+$")) {
                cleaned.add(stripped);
            }
        }
        return cleaned;
    }

    /**
     * Splits text into sentence/line units for structured NLP extraction.
     */
    public List<String> splitIntoSentences(String text) {
        if (text == null || text.isBlank()) {
            return Collections.emptyList();
        }
        return Arrays.stream(text.split("(?<=[.!?])\\s+|\\r?\\n"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toList());
    }

    /**
     * Computes TF-IDF cosine similarity (0.0 to 1.0) between a query document (JD)
     * and a target document (resume) using a shared corpus for IDF calculation.
     */
    public double computeTfidfCosineSimilarity(String queryText, String targetText, List<String> corpusDocuments) {
        List<String> queryTokens = tokenizeAndClean(queryText);
        List<String> targetTokens = tokenizeAndClean(targetText);
        if (queryTokens.isEmpty() || targetTokens.isEmpty()) {
            return 0.0;
        }

        List<List<String>> allDocs = new ArrayList<>();
        allDocs.add(queryTokens);
        allDocs.add(targetTokens);
        if (corpusDocuments != null) {
            for (String doc : corpusDocuments) {
                List<String> tokens = tokenizeAndClean(doc);
                if (!tokens.isEmpty()) {
                    allDocs.add(tokens);
                }
            }
        }

        Map<String, Double> idf = computeIdf(allDocs);
        Map<String, Double> queryVec = computeTfIdfVector(queryTokens, idf);
        Map<String, Double> targetVec = computeTfIdfVector(targetTokens, idf);

        return cosineSimilarity(queryVec, targetVec);
    }

    private Map<String, Double> computeIdf(List<List<String>> documents) {
        Map<String, Integer> docFreq = new HashMap<>();
        for (List<String> doc : documents) {
            Set<String> uniqueTerms = new HashSet<>(doc);
            for (String term : uniqueTerms) {
                docFreq.merge(term, 1, Integer::sum);
            }
        }
        int totalDocs = documents.size();
        Map<String, Double> idf = new HashMap<>();
        for (Map.Entry<String, Integer> entry : docFreq.entrySet()) {
            double val = Math.log((totalDocs + 1.0) / (entry.getValue() + 1.0)) + 1.0;
            idf.put(entry.getKey(), val);
        }
        return idf;
    }

    private Map<String, Double> computeTfIdfVector(List<String> tokens, Map<String, Double> idf) {
        Map<String, Integer> counts = new HashMap<>();
        for (String t : tokens) {
            counts.merge(t, 1, Integer::sum);
        }
        double total = tokens.size();
        Map<String, Double> vector = new HashMap<>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            double tf = entry.getValue() / total;
            double weight = tf * idf.getOrDefault(entry.getKey(), 1.0);
            vector.put(entry.getKey(), weight);
        }
        return vector;
    }

    private double cosineSimilarity(Map<String, Double> v1, Map<String, Double> v2) {
        if (v1.isEmpty() || v2.isEmpty()) {
            return 0.0;
        }
        double dot = 0.0;
        double norm1 = 0.0;
        double norm2 = 0.0;

        for (Map.Entry<String, Double> e : v1.entrySet()) {
            double val = e.getValue();
            norm1 += val * val;
            if (v2.containsKey(e.getKey())) {
                dot += val * v2.get(e.getKey());
            }
        }
        for (double val : v2.values()) {
            norm2 += val * val;
        }
        if (norm1 == 0.0 || norm2 == 0.0) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, dot / (Math.sqrt(norm1) * Math.sqrt(norm2))));
    }
}
