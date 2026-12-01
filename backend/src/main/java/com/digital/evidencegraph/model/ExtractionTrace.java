package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "extraction_traces")
public class ExtractionTrace {

    @Id
    private String id;

    private String runId;

    private String extractionMethod;

    private String documentId;

    private String chunkId;

    @Builder.Default
    private String promptVersion = "v1.0";

    private String rawOutput;

    @Builder.Default
    private boolean parsed = true;

    private String parseError;

    private long latencyMs;

    @CreatedDate
    private Instant createdAt;
}
