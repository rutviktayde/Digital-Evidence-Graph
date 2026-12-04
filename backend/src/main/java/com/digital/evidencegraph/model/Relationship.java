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
@Document(collection = "relationships")
@CompoundIndex(name = "from_node_idx", def = "{'projectId': 1, 'from.id': 1}")
@CompoundIndex(name = "to_node_idx", def = "{'projectId': 1, 'to.id': 1}")
public class Relationship {

    @Id
    private String id;

    private String projectId;

    @Builder.Default
    private NodeReference from = new NodeReference();

    @Builder.Default
    private NodeReference to = new NodeReference();

    private String type;

    @Builder.Default
    private boolean directed = true;

    @Builder.Default
    private double weight = 0.1; // Cost metric for Dijkstra: 1.0 - confidence

    @Builder.Default
    private double confidence = 0.9;

    @Builder.Default
    private List<String> supportingClaimIds = new ArrayList<>();

    @Builder.Default
    private List<String> evidenceFragmentIds = new ArrayList<>();

    @Builder.Default
    private String evidenceStatus = "UNVERIFIED"; // VERIFIED | UNVERIFIED | INFERRED | CONTRADICTED

    @Builder.Default
    private String corroborationStatus = "SINGLE_SOURCE"; // SINGLE_SOURCE | CORROBORATED | INFERRED | CONTRADICTED

    @Builder.Default
    private List<String> documentIds = new ArrayList<>();

    @Builder.Default
    private List<String> timestamps = new ArrayList<>();

    @Builder.Default
    private List<String> conflictIds = new ArrayList<>();

    private String explanation;

    @Builder.Default
    private String derivation = "EXTRACTED"; // EXTRACTED | INFERRED | MANUAL

    private String runId;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NodeReference {
        @Builder.Default
        private String kind = "ENTITY"; // ENTITY | CLAIM | EVENT | DOCUMENT | EVIDENCE_FRAGMENT
        private String id;
    }
}
