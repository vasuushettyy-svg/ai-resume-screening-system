package com.resumescreening.service;

import com.resumescreening.dto.ScreeningResultDto;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Exports screening results into RFC-4180 compliant CSV format.
 */
@Service
public class CsvExportService {

    public String exportScreeningResultsToCsv(List<ScreeningResultDto> results) {
        StringBuilder csv = new StringBuilder();
        csv.append("Rank,Candidate Name,Job Title,Overall Relevance Score,Skill Match Score,Semantic Score,TF-IDF Score,Project Relevance Score,Experience Relevance Score,Weka ML Score,Estimated Experience (Years),Matched Skills,Missing Skills,Explanation\n");

        for (ScreeningResultDto r : results) {
            csv.append(r.getRankPosition()).append(",")
               .append(escapeCsv(r.getCandidateName())).append(",")
               .append(escapeCsv(r.getJobTitle())).append(",")
               .append(r.getOverallScore()).append(",")
               .append(r.getSkillMatchScore()).append(",")
               .append(r.getSemanticScore()).append(",")
               .append(r.getTfidfScore()).append(",")
               .append(r.getProjectRelevanceScore()).append(",")
               .append(r.getExperienceRelevanceScore()).append(",")
               .append(r.getWekaScore()).append(",")
               .append(r.getEstimatedExperienceYears()).append(",")
               .append(escapeCsv(String.join("; ", r.getMatchedSkills()))).append(",")
               .append(escapeCsv(String.join("; ", r.getMissingSkills()))).append(",")
               .append(escapeCsv(r.getExplanation()))
               .append("\n");
        }
        return csv.toString();
    }

    private String escapeCsv(String value) {
        if (value == null) return "\"\"";
        String cleaned = value.replace("\"", "\"\"").replace("\r", " ").replace("\n", " ");
        return "\"" + cleaned + "\"";
    }
}
