package com.digital.evidencegraph;

import com.digital.evidencegraph.dsa.algo.CycleDetector;
import com.digital.evidencegraph.dsa.algo.GraphAlgorithms;
import com.digital.evidencegraph.dsa.ds.*;
import com.digital.evidencegraph.model.Claim;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class DsaGraphEngineTest {

    @Test
    public void testCustomHashTable() {
        CustomHashTable<String, Integer> table = new CustomHashTable<>();
        table.put("Acme", 100);
        table.put("Nexus", 200);

        assertEquals(100, table.get("Acme"));
        assertEquals(200, table.get("Nexus"));
        assertNull(table.get("Unknown"));
        assertTrue(table.containsKey("Acme"));
    }

    @Test
    public void testBinaryHeapPriorityQueue() {
        BinaryHeap<Integer> minHeap = new BinaryHeap<Integer>(Comparator.<Integer>naturalOrder());
        minHeap.insert(50);
        minHeap.insert(10);
        minHeap.insert(30);

        assertEquals(10, minHeap.extract());
        assertEquals(30, minHeap.extract());
        assertEquals(50, minHeap.extract());
        assertTrue(minHeap.isEmpty());
    }

    @Test
    public void testGraphBfsAndDijkstra() {
        CustomGraph<String> graph = new CustomGraph<>();
        graph.addEdge("A", "B", "CITES", 0.1, 0.9);
        graph.addEdge("B", "C", "CITES", 0.2, 0.8);
        graph.addEdge("A", "C", "CITES", 0.5, 0.5);

        Set<String> k1 = GraphAlgorithms.findKNeighborhood(graph, "A", 1);
        assertTrue(k1.contains("B"));
        assertTrue(k1.contains("C"));

        GraphAlgorithms.PathResult<String> path = GraphAlgorithms.findMostReliablePath(graph, "A", "C");
        assertTrue(path.isFound());
        assertEquals(List.of("A", "B", "C"), path.getPath(), "Dijkstra should choose A -> B -> C (cost 0.3) over direct A -> C (cost 0.5)");
    }

    @Test
    public void testCycleDetectorCircularSourcing() {
        CustomGraph<String> graph = new CustomGraph<>();
        graph.addEdge("DocA", "DocB", "CITES", 1.0, 1.0);
        graph.addEdge("DocB", "DocC", "CITES", 1.0, 1.0);
        graph.addEdge("DocC", "DocA", "CITES", 1.0, 1.0); // Circular loop

        CycleDetector.CycleResult<String> result = CycleDetector.detectCycles(graph);
        assertTrue(result.isHasCycle(), "Should detect circular sourcing between DocA, DocB, and DocC");
    }

    @Test
    public void testTrieAliasLookup() {
        Trie trie = new Trie();
        trie.insert("John Smith", "id_1", "John Smith");
        trie.insert("J. Smith", "id_1", "John Smith");

        assertEquals("id_1", trie.searchExact("J. Smith").orElse(null));
        assertEquals("id_1", trie.searchExact("john smith").orElse(null));
        List<String> suggestions = trie.autocomplete("j", 5);
        assertTrue(suggestions.contains("John Smith"));
    }

    @Test
    public void testAvlTreeTimelineRange() {
        AvlTree<String, Claim> avl = new AvlTree<>();
        Claim c1 = Claim.builder().id("1").text("Jan 2024").build();
        Claim c2 = Claim.builder().id("2").text("Feb 2024").build();
        Claim c3 = Claim.builder().id("3").text("Jul 2024").build();

        avl.insert("2024-01-15", c1);
        avl.insert("2024-02-20", c2);
        avl.insert("2024-07-01", c3);

        List<Claim> q = avl.findRange("2024-01-01", "2024-03-01");
        assertEquals(2, q.size(), "Should find Jan and Feb claims, but not Jul");
    }

    @Test
    public void testUnionFindEntityDeduplication() {
        UnionFind<String> dsu = new UnionFind<>();
        dsu.add("Acme Corp");
        dsu.add("ACME Inc");
        dsu.add("Nexus");

        assertFalse(dsu.connected("Acme Corp", "ACME Inc"));
        dsu.union("Acme Corp", "ACME Inc");
        assertTrue(dsu.connected("Acme Corp", "ACME Inc"));
        assertFalse(dsu.connected("Acme Corp", "Nexus"));
    }
}
