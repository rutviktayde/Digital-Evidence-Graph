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
@Document(collection = "documents")
@CompoundIndex(name = "project_sha256_idx", def = "{'projectId': 1, 'sha256': 1}")
@CompoundIndex(name = "user_project_idx", def = "{'userId': 1, 'projectId': 1}")
public class DocumentMetadata {

    @Id
    private String id;

    private String userId;

    private String projectId;

    private String runId;

    private String title;

    private String originalName;

    private String format; // PDF | DOCX | TXT | IMAGE | OTHER

    private String mime;

    private long sizeBytes;

    private String sha256;

    @Builder.Default
    private GridFsRef file = new GridFsRef();

    @Builder.Default
    private String status = "UPLOADED"; // UPLOADED | EXTRACTING | EXTRACTED | ANALYZED | FAILED

    private String error;

    @Builder.Default
    private int pageCount = 1;

    @Builder.Default
    private String language = "en";

    @Builder.Default
    private BibliographicInfo bibliographic = new BibliographicInfo();

    @Builder.Default
    private double userWeight = 0.5; // Source credibility: [0.0, 1.0]

    @Builder.Default
    private List<String> cites = new ArrayList<>(); // Document IDs cited

    @Builder.Default
    private Map<String, Object> meta = new HashMap<>(); // Format-specific details

    @Builder.Default
    private DocumentStats stats = new DocumentStats();

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    private Instant deletedAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GridFsRef {
        @Builder.Default
        private String bucket = "fs";
        private String gridfsId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BibliographicInfo {
        private String author;
        private String publisher;
        private String publishedDate;
        private String url;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DocumentStats {
        @Builder.Default
        private int chunkCount = 0;
        @Builder.Default
        private int entityCount = 0;
        @Builder.Default
        private int claimCount = 0;
    }
}
