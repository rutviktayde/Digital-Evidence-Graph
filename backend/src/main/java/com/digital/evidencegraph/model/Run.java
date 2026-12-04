package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "runs")
public class Run {

    @Id
    private String id;

    private String projectId;

    private String userId;

    @Builder.Default
    private String trigger = "INITIAL"; // INITIAL | RESEARCH_MORE | RECOMPUTE

    @Builder.Default
    private List<String> documentIds = new ArrayList<>();

    @Builder.Default
    private String status = "RUNNING"; // RUNNING | COMPLETED | FAILED

    private Instant startedAt;

    private Instant finishedAt;

    @Builder.Default
    private ModelInfo model = new ModelInfo();

    @Builder.Default
    private RunCounters counters = new RunCounters();

    private String error;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ModelInfo {
        @Builder.Default
        private String name = "qwen3.5:4b";
        @Builder.Default
        private double temperature = 0.0;
        @Builder.Default
        private String promptVersion = "v1.0";
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RunCounters {
        @Builder.Default
        private int chunks = 0;
        @Builder.Default
        private int entities = 0;
        @Builder.Default
        private int claims = 0;
        @Builder.Default
        private int conflicts = 0;
        @Builder.Default
        private long evidenceFragments = 0;
        @Builder.Default
        private int events = 0;
        @Builder.Default
        private int findings = 0;
    }
}
