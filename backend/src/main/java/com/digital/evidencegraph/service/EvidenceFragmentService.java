package com.digital.evidencegraph.service;

import com.digital.evidencegraph.model.EvidenceFragment;
import com.digital.evidencegraph.repository.Repositories.EvidenceFragmentRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;

/**
 * Service responsible for creation and de‑duplication of EvidenceFragments.
 * The identity is a compound of projectId, runId, documentId, chunkId, charStart and charEnd.
 */
@Service
@RequiredArgsConstructor
public class EvidenceFragmentService {
    private static final Logger log = LoggerFactory.getLogger(EvidenceFragmentService.class);
    private final EvidenceFragmentRepository fragmentRepo;

    /**
     * Creates a fragment if it does not already exist.
     * Returns the persisted fragment (existing or newly created).
     */
    public EvidenceFragment createOrGetFragment(String projectId, String runId, String documentId,
                                                String chunkId, int charStart, int charEnd,
                                                String text, String locationInfo,
                                                String documentSha256) {
        // Validate offsets
        if (charStart < 0 || charEnd <= charStart) {
            log.warn("Invalid fragment offsets [{}-{}] for chunk {} – skipping", charStart, charEnd, chunkId);
            return null;
        }
        // Validate text
        if (text == null || text.isBlank()) {
            log.warn("Invalid fragment text (null or blank) for chunk {} – skipping", chunkId);
            return null;
        }
        // Attempt to find existing fragment by compound key
        Optional<EvidenceFragment> existing = fragmentRepo
                .findByProjectIdAndRunIdAndDocumentIdAndChunkIdAndCharStartAndCharEnd(projectId, runId, documentId, chunkId, charStart, charEnd);
        if (existing.isPresent()) {
            return existing.get();
        }
        // Otherwise create a new fragment
        EvidenceFragment fragment = EvidenceFragment.builder()
                .projectId(projectId)
                .runId(runId)
                .documentId(documentId)
                .chunkId(chunkId)
                .charStart(charStart)
                .charEnd(charEnd)
                .text(text)
                .locationInfo(locationInfo)
                .documentSha256(documentSha256)
                .createdAt(Instant.now())
                .build();
        try {
            return fragmentRepo.save(fragment);
        } catch (DuplicateKeyException dke) {
            // Race condition – fetch the fragment again
            return fragmentRepo
                    .findByProjectIdAndRunIdAndDocumentIdAndChunkIdAndCharStartAndCharEnd(projectId, runId, documentId, chunkId, charStart, charEnd)
                    .orElseThrow(() -> dke);
        }
    }
}
