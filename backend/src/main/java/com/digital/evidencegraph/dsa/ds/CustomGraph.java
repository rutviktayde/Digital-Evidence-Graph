package com.digital.evidencegraph.dsa.ds;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.*;

/**
 * DSA Module: Custom Adjacency List Graph implementation with directed weighted edges.
 */
public class CustomGraph<V> {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Edge<V> {
        private V from;
        private V to;
        private String type;
        private double weight;     // Cost for Dijkstra (e.g. 1.0 - confidence)
        private double confidence; // Original confidence [0.0, 1.0]
    }

    private final Map<V, List<Edge<V>>> adjacencyList = new HashMap<>();

    public void addNode(V node) {
        adjacencyList.putIfAbsent(node, new ArrayList<>());
    }

    public void addEdge(V from, V to, String type, double weight, double confidence) {
        addNode(from);
        addNode(to);
        adjacencyList.get(from).add(new Edge<>(from, to, type, weight, confidence));
    }

    public List<Edge<V>> getNeighbors(V node) {
        return adjacencyList.getOrDefault(node, Collections.emptyList());
    }

    public Set<V> getAllNodes() {
        return adjacencyList.keySet();
    }

    public int getNodeCount() {
        return adjacencyList.size();
    }

    public int getEdgeCount() {
        return adjacencyList.values().stream().mapToInt(List::size).sum();
    }

    public void clear() {
        adjacencyList.clear();
    }
}
