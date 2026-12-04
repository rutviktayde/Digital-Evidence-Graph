package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.Map;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "claims")
@CompoundIndex(name = "project_subj_pred_idx", def = "{'projectId': 1, 'subjectId': 1, 'predicate': 1}")
@CompoundIndex(name = "doc_claim_idx", def = "{'documentId': 1}")
public class Claim {

    @Id
    private String id;

    private String projectId;

    private String documentId;

    private String chunkId;

    @Builder.Default
    private Mention.TextSpan span = new Mention.TextSpan();

    private String text;

    private String subjectId; // Canonical entity ID

    private String subjectName; // Preserved surface subject label

    private String predicate;

    private String objectId; // Canonical entity ID (if object is an entity)

    private String objectName; // Preserved surface object label

    private Map<String, Object> objectValue; // Literal value (if object is literal/date/amount)

    @Builder.Default
    private ClaimTime time = new ClaimTime();

    @Builder.Default
    private String polarity = "POSITIVE"; // POSITIVE | NEGATIVE | UNCERTAIN

    @Builder.Default
    private double confidence = 0.85;

    @Builder.Default
    private ClaimMetrics metrics = new ClaimMetrics();

    private String runId;

    @Builder.Default
    private String origin = "AI"; // AI | MANUAL

    @Builder.Default
    private boolean locked = false;




    @Builder.Default
    private List<String> evidenceFragmentIds = new java.util.ArrayList<>();
    /** Whether the source text for this claim was verified against a persisted fragment. */
    @Builder.Default
    private String evidenceStatus = "UNVERIFIED"; // VERIFIED | UNVERIFIED
    private String extractionMethod;
    private String speaker;
    private String location;
    private String locationEntityId; // Resolved LOCATION entity ID if available
    private String eventId; // Linked Event ID if correlated with an event
    private String modality;
    private String observationType;
    @Builder.Default
    private String humanReviewStatus = "PENDING";

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ClaimTime {
        private String start;
        private String end;
        @Builder.Default
        private String precision = "EXACT"; // YEAR | MONTH | DAY | EXACT | APPROXIMATE
        @Builder.Default
        private boolean approximate = false;
        private String raw;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ClaimMetrics {
        @Builder.Default
        private int supportCount = 0;
        @Builder.Default
        private int contradictCount = 0;
        @Builder.Default
        private double aggregatedConfidence = 0.0;
    }
}
