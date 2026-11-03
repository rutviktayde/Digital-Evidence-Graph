package com.digital.evidencegraph.dsa.service;

import com.digital.evidencegraph.dsa.algo.CycleDetector;
import com.digital.evidencegraph.dsa.algo.GraphAlgorithms;
import com.digital.evidencegraph.dsa.ds.AvlTree;
import com.digital.evidencegraph.dsa.ds.CustomGraph;
import com.digital.evidencegraph.dsa.ds.Trie;
import com.digital.evidencegraph.dsa.ds.UnionFind;
import com.digital.evidencegraph.model.Claim;
import com.digital.evidencegraph.model.Entity;
import com.digital.evidencegraph.model.Relationship;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class DsaGraphEngineService {

    public CustomGraph<String> buildGraph(List<Entity> entities, List<Relationship> relationships) {
        CustomGraph<String> graph = new CustomGraph<>();
        for (Entity e : entities) {
            graph.addNode(e.getId());
        }
        for (Relationship r : relationships) {
            if (r.getFrom() != null && r.getTo() != null) {
                graph.addEdge(
                        r.getFrom().getId(),
                        r.getTo().getId(),
                        r.getType(),
                        r.getWeight(),
                        r.getConfidence()
                );
            }
        }
        return graph;
    }

    public Trie buildAliasTrie(List<Entity> entities) {
        Trie trie = new Trie();
        for (Entity e : entities) {
            trie.insert(e.getCanonicalName(), e.getId(), e.getCanonicalName());
            if (e.getAliases() != null) {
                for (String alias : e.getAliases()) {
                    trie.insert(alias, e.getId(), e.getCanonicalName());
                }
            }
        }
        return trie;
    }

    public AvlTree<String, Claim> buildTimelineIndex(List<Claim> claims) {
        AvlTree<String, Claim> avl = new AvlTree<>();
        for (Claim c : claims) {
            if (c.getTime() != null && c.getTime().getStart() != null) {
                avl.insert(c.getTime().getStart(), c);
            }
        }
        return avl;
    }

    public Set<String> getBfsNeighborhood(CustomGraph<String> graph, String startNodeId, int hops) {
        return GraphAlgorithms.findKNeighborhood(graph, startNodeId, hops);
    }

    public GraphAlgorithms.PathResult<String> findReliablePath(CustomGraph<String> graph, String sourceId, String targetId) {
        return GraphAlgorithms.findMostReliablePath(graph, sourceId, targetId);
    }

    public CycleDetector.CycleResult<String> detectDocumentCircularSourcing(CustomGraph<String> documentCitationGraph) {
        return CycleDetector.detectCycles(documentCitationGraph);
    }
}
