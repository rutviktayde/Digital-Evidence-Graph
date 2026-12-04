package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "conflicts")
@CompoundIndex(name = "project_status_idx", def = "{'projectId': 1, 'status': 1}")
public class Conflict {

    @Id
    private String id;

    private String projectId;

    private String claimAId;

    private String claimBId;

    @Builder.Default
    private List<String> documentIds = new ArrayList<>();

    private String ruleId; // e.g., FunctionalPredicateRule, TemporalContradictionRule, PolarityConflictRule, LocationPresenceConflictRule

    private String conflictType; // POLARITY_INVERSION | FUNCTIONAL_COLLISION | TEMPORAL_CONFLICT | LOCATION_OVERLAP

    @Builder.Default
    private String severity = "MEDIUM"; // LOW | MEDIUM | HIGH

    @Builder.Default
    private double confidence = 0.8;

    private String explanation;

    private String benignNote;

    @Builder.Default
    private boolean approximateTimeInvolvement = false;

    @Builder.Default
    private List<String> evidenceFragmentIds = new ArrayList<>();

    @Builder.Default
    private List<String> relevantTimestamps = new ArrayList<>();

    @Builder.Default
    private List<String> entityIds = new ArrayList<>();

    @Builder.Default
    private String status = "OPEN"; // OPEN | REVIEWED | RESOLVED | DISMISSED

    private String reviewerNote;

    private String runId;
}
