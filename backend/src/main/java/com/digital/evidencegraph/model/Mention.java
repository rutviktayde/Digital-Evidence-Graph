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
@Document(collection = "mentions")
@CompoundIndex(name = "doc_entity_idx", def = "{'documentId': 1, 'entityId': 1}")
@CompoundIndex(name = "project_entity_idx", def = "{'projectId': 1, 'entityId': 1}")
public class Mention {

    @Id
    private String id;

    private String projectId;

    private String documentId;

    private String chunkId;

    private String entityId;

    private String surfaceText;

    @Builder.Default
    private TextSpan span = new TextSpan();

    @Builder.Default
    private double confidence = 1.0;

    private String runId;

    @Builder.Default
    private String origin = "AI"; // AI | MANUAL

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TextSpan {
        @Builder.Default
        private int start = 0;
        @Builder.Default
        private int end = 0;
    }
}
