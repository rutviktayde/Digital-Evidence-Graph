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
        private List<HasseEdge> coveringEdges;
        private Map<String, Integer> elementLevels;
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
        List<String> uniqueElements = new ArrayList<>(new LinkedHashSet<>(elements != null ? elements : List.of()));
        Set<String> elementSet = new HashSet<>(uniqueElements);

        // Step 1: Remove reflexive loops and edges referencing unknown nodes
        Set<String> strict = new HashSet<>();
        if (relationPairs != null) {
            for (String pair : relationPairs) {
                String[] parts = pair.split("->", 2);
                if (parts.length == 2 && !parts[0].equals(parts[1])
                        && elementSet.contains(parts[0]) && elementSet.contains(parts[1])) {
                    strict.add(pair);
                }
            }
        }

        // Step 2: Transitive Reduction (Covering Relation)
        List<HasseEdge> coveringEdges = new ArrayList<>();
        for (String pair : strict) {
            String[] parts = pair.split("->", 2);
            String x = parts[0];
            String z = parts[1];

            boolean hasIntermediate = false;
            for (String y : uniqueElements) {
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

        // Step 3: Compute Topological Levels (guarding against cycles in real-world graphs)
        Map<String, Integer> inDegree = new HashMap<>();
        Map<String, List<String>> adj = new HashMap<>();
        for (String e : uniqueElements) {
            inDegree.put(e, 0);
            adj.put(e, new ArrayList<>());
        }
        for (HasseEdge edge : coveringEdges) {
            List<String> nextList = adj.get(edge.getFrom());
            if (nextList != null && inDegree.containsKey(edge.getTo())) {
                nextList.add(edge.getTo());
                inDegree.put(edge.getTo(), inDegree.get(edge.getTo()) + 1);
            }
        }

        Map<String, Integer> levels = new HashMap<>();
        Queue<String> queue = new LinkedList<>();
        for (String e : uniqueElements) {
            if (inDegree.get(e) == 0) {
                queue.add(e);
                levels.put(e, 0);
            }
        }

        int processed = 0;
        while (!queue.isEmpty()) {
            String curr = queue.poll();
            processed++;
            int currLevel = levels.getOrDefault(curr, 0);
            for (String next : adj.getOrDefault(curr, Collections.emptyList())) {
                levels.put(next, Math.max(levels.getOrDefault(next, 0), currLevel + 1));
                inDegree.put(next, inDegree.get(next) - 1);
                if (inDegree.get(next) == 0) {
                    queue.add(next);
                }
            }
        }

        boolean isPoset = (processed == uniqueElements.size());

        return HasseDiagramResult.builder()
                .elements(uniqueElements)
                .coveringEdges(coveringEdges)
                .elementLevels(levels)
                .isPoset(isPoset)
                .build();
    }
}
