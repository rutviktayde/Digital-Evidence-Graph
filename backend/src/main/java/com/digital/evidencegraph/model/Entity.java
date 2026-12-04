package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "entities")
@CompoundIndex(name = "project_name_type_idx", def = "{'projectId': 1, 'type': 1, 'canonicalName': 1}")
public class Entity {

    @Id
    private String id;

    private String projectId;

    private String canonicalName;

    @Builder.Default
    private String type = "OTHER"; // PERSON | ORGANIZATION | ASSET | VEHICLE | LOCATION | EVENT | ACCOUNT | DOCUMENT | PRODUCT | DATE | OTHER

    private String description;

    @Builder.Default
    private List<String> aliases = new ArrayList<>();

    @Builder.Default
    private Map<String, Object> attributes = new HashMap<>();

    @Builder.Default
    private EntityMetrics metrics = new EntityMetrics();

    @Builder.Default
    private double extractionConfidence = 0.0;

    @Builder.Default
    private double resolutionConfidence = 0.0;

    @Builder.Default
    private List<String> claimIds = new ArrayList<>();

    @Builder.Default
    private List<String> evidenceFragmentIds = new ArrayList<>();

    @Builder.Default
    private List<String> documentIds = new ArrayList<>();

    private String firstObservedAt;

    private String lastObservedAt;

    @Builder.Default
    private List<ResolutionDecision> resolutionHistory = new ArrayList<>();

    @Builder.Default
    private Map<String, DocumentContribution> documentContributions = new HashMap<>();

    @Builder.Default
    private List<String> mergedFrom = new ArrayList<>(); // Entity IDs merged via Union-Find

    @Builder.Default
    private String origin = "AI"; // AI | MANUAL

    @Builder.Default
    private boolean locked = false;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EntityMetrics {
        @Builder.Default
        private int mentionCount = 0;
        @Builder.Default
        private int documentCount = 0;
        @Builder.Default
        private double avgConfidence = 0.0;
        @Builder.Default
        private double aggregatedConfidence = 0.0;
        @Builder.Default
        private int degree = 0;
        private Instant updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ResolutionDecision {
        private String surfaceText;
        private String canonicalName;
        private String sourceDocumentId;
        private String chunkId;
        private String runId;
        private String strategy; // EXACT | NORMALIZED_TITLE | NORMALIZED_CORP | INITIAL_MATCH | UNION_FIND | MANUAL | NEW_ENTITY
        private double confidence;
        private String notes;
        private Instant timestamp;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DocumentContribution {
        private String documentId;
        private String documentTitle;
        @Builder.Default
        private int mentionCount = 0;
        @Builder.Default
        private int claimCount = 0;
        @Builder.Default
        private int fragmentCount = 0;
        @Builder.Default
        private double relevanceShare = 0.0; // Share in [0.0, 1.0] computed transparently from mentions + claims + verified fragments
        @Builder.Default
        private double documentWeight = 0.5;
    }
}
