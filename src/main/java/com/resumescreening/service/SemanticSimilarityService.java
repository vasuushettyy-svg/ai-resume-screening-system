package com.resumescreening.service;

import ai.djl.huggingface.translator.TextEmbeddingTranslatorFactory;
import ai.djl.inference.Predictor;
import ai.djl.repository.zoo.Criteria;
import ai.djl.repository.zoo.ZooModel;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Computes semantic similarity between job descriptions and resumes using
 * Deep Java Library (DJL) + ONNX Runtime with sentence-transformers/all-MiniLM-L6-v2.
 * Includes a deterministic n-gram vector fallback if offline model loading fails.
 */
@Service
public class SemanticSimilarityService {

    private static final Logger log = LoggerFactory.getLogger(SemanticSimilarityService.class);
    private static final int FALLBACK_DIM = 384;

    private final NlpFeatureService nlpFeatureService;

    @Value("${app.semantic.model-url:djl://ai.djl.huggingface.onnxruntime/sentence-transformers/all-MiniLM-L6-v2}")
    private String modelUrl = "djl://ai.djl.huggingface.onnxruntime/sentence-transformers/all-MiniLM-L6-v2";

    @Value("${app.semantic.enabled:true}")
    private boolean semanticEnabled = true;

    private volatile ZooModel<String, float[]> model;
    private volatile boolean modelLoadAttempted = false;
    private volatile boolean onnxActive = false;
    private final Object modelLock = new Object();

    private final Map<String, float[]> embeddingCache = new ConcurrentHashMap<>();

    public SemanticSimilarityService(NlpFeatureService nlpFeatureService) {
        this.nlpFeatureService = nlpFeatureService;
    }

    /**
     * Returns semantic similarity in [0.0, 1.0].
     */
    public double computeSimilarity(String textA, String textB) {
        if (textA == null || textA.isBlank() || textB == null || textB.isBlank()) {
            return 0.0;
        }
        String a = truncateForEmbedding(textA);
        String b = truncateForEmbedding(textB);

        ensureModelLoaded();

        if (onnxActive && model != null) {
            try {
                float[] embA = getOrComputeOnnxEmbedding(a);
                float[] embB = getOrComputeOnnxEmbedding(b);
                double sim = cosineSimilarity(embA, embB);
                return Math.max(0.0, Math.min(1.0, sim));
            } catch (Throwable t) {
                log.warn("ONNX embedding inference failed, using TF-IDF & n-gram fallback: {}", t.getMessage());
            }
        }
        return computeFallbackVectorSimilarity(a, b);
    }

    public String getEngineStatus() {
        if (!modelLoadAttempted && semanticEnabled) {
            return "ONNX Runtime (all-MiniLM-L6-v2) - Ready on first screening";
        }
        return onnxActive
                ? "ONNX Runtime (all-MiniLM-L6-v2)"
                : "N-Gram Semantic Vector Fallback";
    }

    private void ensureModelLoaded() {
        if (modelLoadAttempted || !semanticEnabled) {
            return;
        }
        synchronized (modelLock) {
            if (modelLoadAttempted) {
                return;
            }
            modelLoadAttempted = true;
            try {
                log.info("Loading DJL ONNX Runtime sentence embedding model: {}", modelUrl);
                Criteria<String, float[]> criteria = Criteria.builder()
                        .setTypes(String.class, float[].class)
                        .optModelUrls(modelUrl)
                        .optEngine("OnnxRuntime")
                        .optTranslatorFactory(new TextEmbeddingTranslatorFactory())
                        .build();
                model = criteria.loadModel();
                onnxActive = true;
                log.info("Successfully loaded ONNX Runtime embedding model.");
            } catch (Throwable t) {
                onnxActive = false;
                log.warn("Could not load ONNX Runtime model ({}). Falling back to TF-IDF & N-Gram Semantic Vector Similarity.",
                        t.getMessage());
            }
        }
    }

    private float[] getOrComputeOnnxEmbedding(String text) throws Exception {
        String key = "onnx:" + sha256(text);
        float[] cached = embeddingCache.get(key);
        if (cached != null) {
            return cached;
        }
        try (Predictor<String, float[]> predictor = model.newPredictor()) {
            float[] embedding = predictor.predict(text);
            if (embeddingCache.size() > 500) {
                embeddingCache.clear();
            }
            embeddingCache.put(key, embedding);
            return embedding;
        }
    }

    private double computeFallbackVectorSimilarity(String textA, String textB) {
        float[] vecA = buildNGramSemanticVector(textA);
        float[] vecB = buildNGramSemanticVector(textB);
        double ngramSim = Math.max(0.0, Math.min(1.0, cosineSimilarity(vecA, vecB)));
        double tfidfSim = nlpFeatureService.computeTfidfCosineSimilarity(textA, textB, List.of(textA, textB));
        return Math.max(0.0, Math.min(1.0, 0.65 * ngramSim + 0.35 * tfidfSim));
    }

    private float[] buildNGramSemanticVector(String text) {
        float[] vec = new float[FALLBACK_DIM];
        List<String> tokens = nlpFeatureService.tokenizeAndClean(text);
        for (String token : tokens) {
            addHashedFeature(vec, "w:" + token, 1.5f);
            if (token.length() >= 3) {
                for (int i = 0; i <= token.length() - 3; i++) {
                    addHashedFeature(vec, "c3:" + token.substring(i, i + 3), 0.7f);
                }
            }
        }
        for (int i = 0; i < tokens.size() - 1; i++) {
            addHashedFeature(vec, "b:" + tokens.get(i) + "_" + tokens.get(i + 1), 1.2f);
        }
        return vec;
    }

    private void addHashedFeature(float[] vec, String feature, float weight) {
        int h = feature.hashCode();
        int idx = Math.abs(h % FALLBACK_DIM);
        float sign = ((h & 1) == 0) ? 1.0f : -1.0f;
        vec[idx] += sign * weight;
    }

    private double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length || a.length == 0) {
            return 0.0;
        }
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0.0 || normB == 0.0) {
            return 0.0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private String truncateForEmbedding(String text) {
        String compact = text.replaceAll("\\s+", " ").trim();
        return compact.length() <= 1600 ? compact : compact.substring(0, 1600);
    }

    private String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(digest.length, 16); i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(text.hashCode());
        }
    }

    @PreDestroy
    public void close() {
        if (model != null) {
            try {
                model.close();
            } catch (Throwable ignored) {}
        }
    }
}
