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
    private String type = "OTHER"; // PERSON | ORGANIZATION | PRODUCT | LOCATION | DATE | OTHER

    @Builder.Default
    private List<String> aliases = new ArrayList<>();

    @Builder.Default
    private Map<String, Object> attributes = new HashMap<>();

    @Builder.Default
    private EntityMetrics metrics = new EntityMetrics();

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
}
