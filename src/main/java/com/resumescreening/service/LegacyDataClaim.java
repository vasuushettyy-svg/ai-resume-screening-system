package com.resumescreening.service;

import com.resumescreening.model.User;
import com.resumescreening.repository.CandidateRepository;
import com.resumescreening.repository.JobDescriptionRepository;
import com.resumescreening.repository.ScreeningHistoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.security.DigestInputStream;
import java.io.OutputStream;

@Service
public class LegacyDataClaim {
    private final CandidateRepository candidates;
    private final JobDescriptionRepository jobs;
    private final ScreeningHistoryRepository history;

    public LegacyDataClaim(CandidateRepository candidates, JobDescriptionRepository jobs, ScreeningHistoryRepository history) {
        this.candidates = candidates; this.jobs = jobs; this.history = history;
    }

    @Transactional
    public void claim(User owner) {
        var legacyCandidates = candidates.findAllByOwnerIsNull();
        for (var candidate : legacyCandidates) {
            candidate.setOwner(owner);
            if (candidate.getFilePath() != null) {
                try {
                    Path file = Path.of(candidate.getFilePath());
                    if (Files.isRegularFile(file)) {
                        MessageDigest digest = MessageDigest.getInstance("SHA-256");
                        try (var input = new DigestInputStream(Files.newInputStream(file), digest)) {
                            input.transferTo(OutputStream.nullOutputStream());
                        }
                        candidate.setResumeSha256(HexFormat.of().formatHex(digest.digest()));
                    }
                } catch (Exception ignored) { /* Legacy files may have been removed outside the application. */ }
            }
        }
        candidates.saveAll(legacyCandidates);
        jobs.claimUnowned(owner);
        history.claimUnowned(owner);
    }
}
