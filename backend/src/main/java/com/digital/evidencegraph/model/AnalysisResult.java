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
import java.util.HashMap;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "analysis_results")
@CompoundIndex(name = "project_kind_idx", def = "{'projectId': 1, 'kind': 1, 'graphVersion': 1}")
public class AnalysisResult {

    @Id
    private String id;

    private String projectId;

    private int graphVersion;

    private String kind; // TRANSITIVE_CLOSURE | HASSE | TAUTOLOGY | COMBINATIONS | PERMUTATIONS | RELATION_PROPERTIES

    @Builder.Default
    private Map<String, Object> params = new HashMap<>();

    @Builder.Default
    private Map<String, Object> result = new HashMap<>();

    @CreatedDate
    private Instant createdAt;
}
