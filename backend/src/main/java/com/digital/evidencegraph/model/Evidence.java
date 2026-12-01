package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "evidence")
@CompoundIndex(name = "claim_doc_idx", def = "{'claimId': 1, 'documentId': 1}")
@CompoundIndex(name = "project_claim_idx", def = "{'projectId': 1, 'claimId': 1}")
public class Evidence {

    @Id
    private String id;

    private String projectId;

    private String claimId;

    private String documentId;

    private String chunkId;

    @Builder.Default
    private String kind = "SUPPORTS"; // SUPPORTS | CONTRADICTS | NEUTRAL

    @Builder.Default
    private double score = 0.8;

    private String excerpt;

    private String runId;
    private String evidenceFragmentId;


    @Builder.Default
    private String origin = "AI"; // AI | MANUAL
}
