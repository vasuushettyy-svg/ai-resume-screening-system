package com.resumescreening.service;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import weka.classifiers.trees.RandomForest;
import weka.core.Attribute;
import weka.core.DenseInstance;
import weka.core.Instances;

import java.util.ArrayList;

/**
 * Weka Machine Learning relevance scoring service.
 * Trains a Weka RandomForest regression model over multi-dimensional NLP and semantic features
 * (skill match ratio, TF-IDF cosine similarity, semantic similarity, project relevance,
 * and experience relevance) to compute a decision-support relevance score in [0, 100].
 *
 * Note: This score represents technical & content relevance for decision support only,
 * NOT a probability of hiring success.
 */
@Service
public class WekaScoringService {

    private static final Logger log = LoggerFactory.getLogger(WekaScoringService.class);

    private Instances datasetHeader;
    private RandomForest model;

    @PostConstruct
    public void initModel() throws Exception {
        ArrayList<Attribute> attributes = new ArrayList<>();
        attributes.add(new Attribute("skillMatchRatio"));      // 0..1
        attributes.add(new Attribute("tfidfSimilarity"));      // 0..1
        attributes.add(new Attribute("semanticSimilarity"));   // 0..1
        attributes.add(new Attribute("projectRelevance"));     // 0..1
        attributes.add(new Attribute("experienceRelevance"));  // 0..1
        attributes.add(new Attribute("relevanceScore"));       // 0..100 (target)

        datasetHeader = new Instances("ResumeScreeningTraining", attributes, 60);
        datasetHeader.setClassIndex(5);

        populateCalibrationDataset(datasetHeader);

        model = new RandomForest();
        model.setNumIterations(60);
        model.setSeed(42);
        model.buildClassifier(datasetHeader);
        log.info("Weka RandomForest ML scorer initialized with {} calibration instances.", datasetHeader.numInstances());
    }

    /**
     * Predicts a relevance score (0-100) using the trained Weka RandomForest model.
     */
    public synchronized double predictRelevanceScore(double skillMatchRatio,
                                                     double tfidfSimilarity,
                                                     double semanticSimilarity,
                                                     double projectRelevance,
                                                     double experienceRelevance) {
        try {
            DenseInstance instance = new DenseInstance(6);
            instance.setDataset(datasetHeader);
            instance.setValue(0, clamp01(skillMatchRatio));
            instance.setValue(1, clamp01(tfidfSimilarity));
            instance.setValue(2, clamp01(semanticSimilarity));
            instance.setValue(3, clamp01(projectRelevance));
            instance.setValue(4, clamp01(experienceRelevance));

            double predicted = model.classifyInstance(instance);
            if (Double.isNaN(predicted) || Double.isInfinite(predicted)) {
                throw new IllegalStateException("Invalid Weka prediction value");
            }
            return Math.round(Math.max(0.0, Math.min(100.0, predicted)) * 10.0) / 10.0;
        } catch (Throwable t) {
            log.warn("Weka prediction fallback triggered: {}", t.getMessage());
            double linear = (0.35 * clamp01(skillMatchRatio) + 0.15 * clamp01(tfidfSimilarity)
                    + 0.25 * clamp01(semanticSimilarity) + 0.15 * clamp01(projectRelevance)
                    + 0.10 * clamp01(experienceRelevance)) * 100.0;
            return Math.round(Math.max(0.0, Math.min(100.0, linear)) * 10.0) / 10.0;
        }
    }

    private void populateCalibrationDataset(Instances data) {
        // Generate deterministic domain-calibrated feature combinations across weak -> strong profiles
        double[] levels = {0.05, 0.25, 0.50, 0.75, 0.95};
        for (double sk : levels) {
            for (double sem : levels) {
                for (double proj : new double[]{0.15, 0.55, 0.90}) {
                    double tfidf = Math.min(1.0, (sk * 0.4 + sem * 0.6));
                    double exp = Math.min(1.0, (proj * 0.5 + sk * 0.5));
                    // Grounded relevance index combining skills, semantic alignment, projects, experience, and TF-IDF
                    double target = (0.34 * sk + 0.26 * sem + 0.15 * proj + 0.13 * exp + 0.12 * tfidf) * 100.0;
                    // Reward well-rounded candidates slightly; penalize near-zero skill overlap
                    if (sk < 0.15 && sem < 0.30) {
                        target *= 0.80;
                    } else if (sk >= 0.75 && sem >= 0.70 && proj >= 0.70) {
                        target = Math.min(98.0, target + 3.0);
                    }
                    DenseInstance row = new DenseInstance(6);
                    row.setValue(0, sk);
                    row.setValue(1, tfidf);
                    row.setValue(2, sem);
                    row.setValue(3, proj);
                    row.setValue(4, exp);
                    row.setValue(5, Math.max(0.0, Math.min(100.0, target)));
                    data.add(row);
                }
            }
        }
    }

    private double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }
}
