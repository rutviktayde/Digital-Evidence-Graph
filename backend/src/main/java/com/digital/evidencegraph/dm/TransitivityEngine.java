package com.digital.evidencegraph.dm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * DM Module (Logic Lab): Warshall's Algorithm for Transitive Closure and Binary Relation Properties.
 */
@Service
public class TransitivityEngine {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TransitivityResult {
        private List<String> nodeLabels;
        private boolean[][] initialMatrix;
        private boolean[][] transitiveClosureMatrix;
        private List<InferredRelation> newlyInferredEdges;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class InferredRelation {
        private String from;
        private String to;
        private String reasoning;
    }

    /**
     * Warshall's Algorithm to compute the transitive closure of binary relations.
     * Complexity: O(V^3)
     */
    public TransitivityResult computeTransitiveClosure(List<String> nodes, List<Map.Entry<String, String>> directEdges) {
        int n = nodes.size();
        Map<String, Integer> indexMap = new HashMap<>();
        for (int i = 0; i < n; i++) {
            indexMap.put(nodes.get(i), i);
        }

        boolean[][] w = new boolean[n][n];
        boolean[][] initial = new boolean[n][n];

        for (Map.Entry<String, String> edge : directEdges) {
            Integer fromIdx = indexMap.get(edge.getKey());
            Integer toIdx = indexMap.get(edge.getValue());
            if (fromIdx != null && toIdx != null) {
                w[fromIdx][toIdx] = true;
                initial[fromIdx][toIdx] = true;
            }
        }

        // Warshall's Algorithm
        for (int k = 0; k < n; k++) {
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    w[i][j] = w[i][j] || (w[i][k] && w[k][j]);
                }
            }
        }

        // Identify newly inferred edges
        List<InferredRelation> inferred = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (w[i][j] && !initial[i][j] && i != j) {
                    inferred.add(InferredRelation.builder()
                            .from(nodes.get(i))
                            .to(nodes.get(j))
                            .reasoning(String.format("By transitivity: %s -> ... -> %s", nodes.get(i), nodes.get(j)))
                            .build());
                }
            }
        }

        return TransitivityResult.builder()
                .nodeLabels(nodes)
                .initialMatrix(initial)
                .transitiveClosureMatrix(w)
                .newlyInferredEdges(inferred)
                .build();
    }
}
