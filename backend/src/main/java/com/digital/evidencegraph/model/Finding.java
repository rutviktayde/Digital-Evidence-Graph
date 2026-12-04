package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Structured investigative finding or review lead grounded in connected evidence.
 * Investigative leads are suggestions for human review, never automated accusations.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "findings")
@CompoundIndex(name = "project_finding_status_idx", def = "{'projectId': 1, 'humanReviewStatus': 1}")
public class Finding {

    @Id
    private String id;

    private String projectId;

    private String runId;

    @Builder.Default
    private String kind = "POTENTIAL_CONNECTION"; // CORROBORATION | TIMELINE_CONFLICT | CONTRADICTION | MULTI_EVENT_ENTITY | INSUFFICIENT_EVIDENCE | POTENTIAL_CONNECTION

    private String title;

    private String explanation;

    @Builder.Default
    private List<String> entityIds = new ArrayList<>();

    @Builder.Default
    private List<String> claimIds = new ArrayList<>();

    @Builder.Default
    private List<String> eventIds = new ArrayList<>();

    @Builder.Default
    private List<String> supportingDocumentIds = new ArrayList<>();

    @Builder.Default
    private List<String> contradictingDocumentIds = new ArrayList<>();

    @Builder.Default
    private List<String> evidenceFragmentIds = new ArrayList<>();

    @Builder.Default
    private double confidence = 0.7;

    private String limitations;

    private String recommendedFollowUp;

    @Builder.Default
    private String humanReviewStatus = "PENDING"; // PENDING | REVIEWED | DISMISSED

    private String reviewerNote;

    @CreatedDate
    private Instant createdAt;
}
