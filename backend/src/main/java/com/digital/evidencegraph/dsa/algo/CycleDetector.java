package com.digital.evidencegraph.dsa.algo;

import com.digital.evidencegraph.dsa.ds.CustomGraph;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.*;

/**
 * DSA Module: Circular Sourcing Cycle Detector using DFS graph coloring (White, Gray, Black).
 * Identifies closed feedback loops in document citations (e.g. Doc A -> Doc B -> Doc C -> Doc A).
 */
public class CycleDetector {

    private enum Color { WHITE, GRAY, BLACK }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CycleResult<V> {
        private boolean hasCycle;
        private List<List<V>> detectedCycles;
    }

    public static <V> CycleResult<V> detectCycles(CustomGraph<V> graph) {
        Map<V, Color> color = new HashMap<>();
        Map<V, V> parent = new HashMap<>();
        List<List<V>> cycles = new ArrayList<>();

        for (V node : graph.getAllNodes()) {
            color.put(node, Color.WHITE);
        }

        for (V node : graph.getAllNodes()) {
            if (color.get(node) == Color.WHITE) {
                dfsVisit(node, graph, color, parent, cycles);
            }
        }

        return CycleResult.<V>builder()
                .hasCycle(!cycles.isEmpty())
                .detectedCycles(cycles)
                .build();
    }

    private static <V> void dfsVisit(V u, CustomGraph<V> graph, Map<V, Color> color, Map<V, V> parent, List<List<V>> cycles) {
        color.put(u, Color.GRAY);

        for (CustomGraph.Edge<V> edge : graph.getNeighbors(u)) {
            V v = edge.getTo();
            if (color.get(v) == Color.GRAY) {
                // Back-edge found! Cycle detected.
                List<V> cycle = new ArrayList<>();
                cycle.add(v);
                V curr = u;
                while (curr != null && !curr.equals(v)) {
                    cycle.add(curr);
                    curr = parent.get(curr);
                }
                cycle.add(v);
                Collections.reverse(cycle);
                cycles.add(cycle);
            } else if (color.get(v) == Color.WHITE) {
                parent.put(v, u);
                dfsVisit(v, graph, color, parent, cycles);
            }
        }

        color.put(u, Color.BLACK);
    }
}
