package com.digital.evidencegraph.dbms.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

public class SqlRecords {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SqlProjectRecord {
        private String id;
        private String userId;
        private String name;
        private String status;
        private int graphVersion;
        private Instant createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SqlDocumentRecord {
        private String id;
        private String projectId;
        private String title;
        private String format;
        private long sizeBytes;
        private String sha256;
        private double userWeight;
        private Instant createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SqlEntityRecord {
        private String id;
        private String projectId;
        private String canonicalName;
        private String entityType;
        private int mentionCount;
        private double avgConfidence;
        private int degree;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SqlClaimRecord {
        private String id;
        private String projectId;
        private String documentId;
        private String subjectId;
        private String predicate;
        private String objectId;
        private String polarity;
        private double confidence;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SqlRelationshipRecord {
        private String id;
        private String projectId;
        private String fromId;
        private String toId;
        private String relType;
        private double confidence;
        private double weight;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SqlConflictRecord {
        private String id;
        private String projectId;
        private String claimAId;
        private String claimBId;
        private String ruleId;
        private String severity;
        private String status;
    }
}
