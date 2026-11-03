package com.digital.evidencegraph.dsa.algo;

import com.digital.evidencegraph.dsa.ds.BinaryHeap;
import com.digital.evidencegraph.dsa.ds.CustomGraph;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.*;

/**
 * DSA Module: BFS Neighborhood Search and Dijkstra's Most Reliable Path.
 */
public class GraphAlgorithms {

    // --- 1. BFS Neighborhood Search ---
    public static <V> Set<V> findKNeighborhood(CustomGraph<V> graph, V startNode, int maxHops) {
        Set<V> visited = new HashSet<>();
        if (startNode == null || !graph.getAllNodes().contains(startNode)) {
            return visited;
        }

        Queue<V> queue = new LinkedList<>();
        queue.add(startNode);
        visited.add(startNode);

        int currentHop = 0;
        while (!queue.isEmpty() && currentHop < maxHops) {
            int levelSize = queue.size();
            for (int i = 0; i < levelSize; i++) {
                V current = queue.poll();
                for (CustomGraph.Edge<V> edge : graph.getNeighbors(current)) {
                    V neighbor = edge.getTo();
                    if (!visited.contains(neighbor)) {
                        visited.add(neighbor);
                        queue.add(neighbor);
                    }
                }
            }
            currentHop++;
        }

        return visited;
    }

    // --- 2. Dijkstra's Most Reliable Path ---
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PathResult<V> {
        private boolean found;
        private List<V> path;
        private double totalCost;
        private double aggregateReliability;
    }

    private static class NodeDistance<V> {
        final V node;
        final double dist;

        NodeDistance(V node, double dist) {
            this.node = node;
            this.dist = dist;
        }
    }

    public static <V> PathResult<V> findMostReliablePath(CustomGraph<V> graph, V source, V target) {
        if (!graph.getAllNodes().contains(source) || !graph.getAllNodes().contains(target)) {
            return PathResult.<V>builder().found(false).path(Collections.emptyList()).build();
        }

        Map<V, Double> distances = new HashMap<>();
        Map<V, V> predecessors = new HashMap<>();
        for (V node : graph.getAllNodes()) {
            distances.put(node, Double.POSITIVE_INFINITY);
        }
        distances.put(source, 0.0);

        BinaryHeap<NodeDistance<V>> pq = new BinaryHeap<>(Comparator.comparingDouble(nd -> nd.dist));
        pq.insert(new NodeDistance<>(source, 0.0));

        Set<V> settled = new HashSet<>();

        while (!pq.isEmpty()) {
            NodeDistance<V> current = pq.extract();
            V u = current.node;

            if (settled.contains(u)) continue;
            settled.add(u);

            if (u.equals(target)) break;

            for (CustomGraph.Edge<V> edge : graph.getNeighbors(u)) {
                V v = edge.getTo();
                if (!settled.contains(v)) {
                    double newDist = distances.get(u) + edge.getWeight();
                    if (newDist < distances.get(v)) {
                        distances.put(v, newDist);
                        predecessors.put(v, u);
                        pq.insert(new NodeDistance<>(v, newDist));
                    }
                }
            }
        }

        if (distances.get(target) == Double.POSITIVE_INFINITY) {
            return PathResult.<V>builder().found(false).path(Collections.emptyList()).build();
        }

        // Reconstruct path
        LinkedList<V> path = new LinkedList<>();
        V curr = target;
        while (curr != null) {
            path.addFirst(curr);
            curr = predecessors.get(curr);
        }

        double totalWeight = distances.get(target);
        // Reliability is inverted back: product of confidences or exponential mapping
        double reliability = Math.max(0.01, 1.0 - (totalWeight / path.size()));

        return PathResult.<V>builder()
                .found(true)
                .path(path)
                .totalCost(totalWeight)
                .aggregateReliability(reliability)
                .build();
    }
}
