package com.digital.evidencegraph.dm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * DM Module (Logic Lab): Computes the Transitive Reduction for Posets (Hasse Diagrams)
 * and calculates topological layer levels for hierarchical rendering.
 */
@Service
public class HasseDiagramGenerator {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class HasseDiagramResult {
        private List<String> elements;
        private List<HasseEdge> coveringEdges; // Direct covering relations (transitive reduction)
        private Map<String, Integer> elementLevels; // Level/rank for rendering
        private boolean isPoset;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class HasseEdge {
        private String from;
        private String to;
    }

    public HasseDiagramResult generateHasseDiagram(List<String> elements, Set<String> relationPairs) {
        // Step 1: Remove reflexive loops
        Set<String> strict = new HashSet<>();
        for (String pair : relationPairs) {
            String[] parts = pair.split("->");
            if (parts.length == 2 && !parts[0].equals(parts[1])) {
                strict.add(pair);
            }
        }

        // Step 2: Transitive Reduction (Covering Relation)
        // Edge (x, z) is removed if there exists y != x, y != z such that (x, y) and (y, z) exist.
        List<HasseEdge> coveringEdges = new ArrayList<>();
        for (String pair : strict) {
            String[] parts = pair.split("->");
            String x = parts[0];
            String z = parts[1];

            boolean hasIntermediate = false;
            for (String y : elements) {
                if (!y.equals(x) && !y.equals(z)) {
                    if (strict.contains(x + "->" + y) && strict.contains(y + "->" + z)) {
                        hasIntermediate = true;
                        break;
                    }
                }
            }

            if (!hasIntermediate) {
                coveringEdges.add(new HasseEdge(x, z));
            }
        }

        // Step 3: Compute Topological Levels
        Map<String, Integer> inDegree = new HashMap<>();
        Map<String, List<String>> adj = new HashMap<>();
        for (String e : elements) {
            inDegree.put(e, 0);
            adj.put(e, new ArrayList<>());
        }
        for (HasseEdge edge : coveringEdges) {
            adj.get(edge.getFrom()).add(edge.getTo());
            inDegree.put(edge.getTo(), inDegree.get(edge.getTo()) + 1);
        }

        Map<String, Integer> levels = new HashMap<>();
        Queue<String> queue = new LinkedList<>();
        for (String e : elements) {
            if (inDegree.get(e) == 0) {
                queue.add(e);
                levels.put(e, 0);
            }
        }

        while (!queue.isEmpty()) {
            String curr = queue.poll();
            int currLevel = levels.getOrDefault(curr, 0);
            for (String next : adj.get(curr)) {
                levels.put(next, Math.max(levels.getOrDefault(next, 0), currLevel + 1));
                inDegree.put(next, inDegree.get(next) - 1);
                if (inDegree.get(next) == 0) {
                    queue.add(next);
                }
            }
        }

        return HasseDiagramResult.builder()
                .elements(elements)
                .coveringEdges(coveringEdges)
                .elementLevels(levels)
                .isPoset(true)
                .build();
    }
}
