package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Provenance fragment that links a claim to an exact excerpt of a chunk.
 * Offsets are zero‑based and end‑exclusive, relative to the chunk text.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "evidenceFragments")
@CompoundIndex(name = "proj_run_doc_chunk_span_unique_idx", def = "{'projectId': 1, 'runId': 1, 'documentId': 1, 'chunkId': 1, 'charStart': 1, 'charEnd': 1}", unique = true)
public class EvidenceFragment {
    @Id
    private String id;

    private String projectId;
    private String documentId;
    private String chunkId;

    /** Exact excerpt text extracted from the chunk. */
    private String text;

    /** Free‑form location information (page, paragraph, subPart). */
    private String locationInfo;

    /** Chunk‑relative character offsets (zero‑based, end‑exclusive). */
    private int charStart;
    private int charEnd;

    /** SHA‑256 of the original document content. */
    private String documentSha256;

    /** Extraction run that produced this fragment. */
    private String runId;

    @Builder.Default
    private String verificationStatus = "VERIFIED"; // VERIFIED | UNVERIFIED

    @Builder.Default
    private Instant createdAt = Instant.now();
}
