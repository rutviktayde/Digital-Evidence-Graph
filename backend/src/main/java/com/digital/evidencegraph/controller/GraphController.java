package com.digital.evidencegraph.controller;

import com.digital.evidencegraph.dsa.algo.CycleDetector;
import com.digital.evidencegraph.dsa.algo.GraphAlgorithms;
import com.digital.evidencegraph.dsa.ds.CustomGraph;
import com.digital.evidencegraph.dsa.service.DsaGraphEngineService;
import com.digital.evidencegraph.model.*;
import com.digital.evidencegraph.repository.Repositories.*;
import com.digital.evidencegraph.service.PipelineOrchestrationService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class GraphController {

    private final PipelineOrchestrationService pipelineService;
    private final DsaGraphEngineService dsaGraphService;

    private final DocumentRepository docRepo;
    private final EntityRepository entityRepo;
    private final ClaimRepository claimRepo;
    private final RelationshipRepository relRepo;
    private final ConflictRepository conflictRepo;
    private final ProjectRepository projectRepo;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GraphNodePayload {
        private String id;
        private String label;
        private String kind; // DOCUMENT | ENTITY | CLAIM | EVENT
        private String type; // Subtype (e.g. PDF/TXT or PERSON/ORGANIZATION)
        private String shape; // "cylinder" for documents, "roundrectangle" for claims, "ellipse" for entities
        private Map<String, Object> metrics;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GraphEdgePayload {
        private String id;
        private String from;
        private String to;
        private String label;
        private double weight;
        private double confidence;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EvidenceGraphResponse {
        private String projectId;
        private int graphVersion;
        private List<GraphNodePayload> nodes;
        private List<GraphEdgePayload> edges;
        private Map<String, Object> summary;
    }

    @PostMapping("/projects/{projectId}/process")
    public ResponseEntity<Run> processProject(@PathVariable String projectId) {
        return ResponseEntity.ok(pipelineService.executePipeline(projectId, "INITIAL", null));
    }

    @Data
    public static class ResearchMoreRequest {
        private List<String> documentIds;
    }

    @PostMapping("/projects/{projectId}/research-more")
    public ResponseEntity<Run> researchMore(@PathVariable String projectId, @RequestBody(required = false) ResearchMoreRequest req) {
        List<String> docIds = req != null ? req.getDocumentIds() : null;
        return ResponseEntity.ok(pipelineService.executePipeline(projectId, "RESEARCH_MORE", docIds));
    }

    @GetMapping("/projects/{projectId}/graph")
    public ResponseEntity<EvidenceGraphResponse> getEvidenceGraph(@PathVariable String projectId) {
        Project project = projectRepo.findById(projectId).orElse(null);
        int version = project != null ? project.getGraphVersion() : 1;

        List<DocumentMetadata> docs = docRepo.findByProjectIdAndDeletedAtIsNull(projectId);
        List<Entity> entities = entityRepo.findByProjectId(projectId);
        List<Claim> claims = claimRepo.findByProjectId(projectId);
        List<Relationship> relationships = relRepo.findByProjectId(projectId);
        List<Conflict> conflicts = conflictRepo.findByProjectId(projectId);

        List<GraphNodePayload> nodes = new ArrayList<>();
        List<GraphEdgePayload> edges = new ArrayList<>();

        // 1. Document Nodes (Represented as Cylindrical Containers)
        for (DocumentMetadata doc : docs) {
            Map<String, Object> docMetrics = new HashMap<>();
            docMetrics.put("format", doc.getFormat());
            docMetrics.put("sizeBytes", doc.getSizeBytes());
            docMetrics.put("pageCount", doc.getPageCount());
            docMetrics.put("userWeight", doc.getUserWeight());
            docMetrics.put("status", doc.getStatus());

            nodes.add(GraphNodePayload.builder()
                    .id("doc_" + doc.getId())
                    .label(doc.getTitle())
                    .kind("DOCUMENT")
                    .type(doc.getFormat())
                    .shape("cylinder") // User explicitly requested cylindrical representation
                    .metrics(docMetrics)
                    .build());
        }

        // 2. Entity Nodes
        for (Entity e : entities) {
            Map<String, Object> eMetrics = new HashMap<>();
            eMetrics.put("mentionCount", e.getMetrics() != null ? e.getMetrics().getMentionCount() : 0);
            eMetrics.put("documentCount", e.getMetrics() != null ? e.getMetrics().getDocumentCount() : 0);
            eMetrics.put("avgConfidence", e.getMetrics() != null ? e.getMetrics().getAvgConfidence() : 0.0);
            eMetrics.put("degree", e.getMetrics() != null ? e.getMetrics().getDegree() : 0);
            eMetrics.put("aliases", e.getAliases());

            nodes.add(GraphNodePayload.builder()
                    .id("ent_" + e.getId())
                    .label(e.getCanonicalName())
                    .kind("ENTITY")
                    .type(e.getType())
                    .shape("ellipse")
                    .metrics(eMetrics)
                    .build());
        }

        // 3. Edges
        for (Relationship r : relationships) {
            if (r.getFrom() != null && r.getTo() != null) {
                edges.add(GraphEdgePayload.builder()
                        .id(r.getId() != null ? r.getId() : UUID.randomUUID().toString())
                        .from("ent_" + r.getFrom().getId())
                        .to("ent_" + r.getTo().getId())
                        .label(r.getType())
                        .weight(r.getWeight())
                        .confidence(r.getConfidence())
                        .build());
            }
        }

        Map<String, Object> summary = Map.of(
                "totalDocuments", docs.size(),
                "totalEntities", entities.size(),
                "totalClaims", claims.size(),
                "totalConflicts", conflicts.size(),
                "graphVersion", version
        );

        return ResponseEntity.ok(EvidenceGraphResponse.builder()
                .projectId(projectId)
                .graphVersion(version)
                .nodes(nodes)
                .edges(edges)
                .summary(summary)
                .build());
    }

    @GetMapping("/projects/{projectId}/graph/dijkstra")
    public ResponseEntity<GraphAlgorithms.PathResult<String>> getShortestPath(
            @PathVariable String projectId,
            @RequestParam String sourceId,
            @RequestParam String targetId) {
        List<Entity> entities = entityRepo.findByProjectId(projectId);
        List<Relationship> relationships = relRepo.findByProjectId(projectId);
        CustomGraph<String> graph = dsaGraphService.buildGraph(entities, relationships);

        return ResponseEntity.ok(dsaGraphService.findReliablePath(graph, sourceId, targetId));
    }

    @GetMapping("/projects/{projectId}/graph/circular-citations")
    public ResponseEntity<CycleDetector.CycleResult<String>> checkCircularCitations(@PathVariable String projectId) {
        List<DocumentMetadata> docs = docRepo.findByProjectIdAndDeletedAtIsNull(projectId);
        CustomGraph<String> citationGraph = new CustomGraph<>();
        for (DocumentMetadata doc : docs) {
            citationGraph.addNode(doc.getId());
            if (doc.getCites() != null) {
                for (String citedDocId : doc.getCites()) {
                    citationGraph.addEdge(doc.getId(), citedDocId, "CITES", 1.0, 1.0);
                }
            }
        }
        return ResponseEntity.ok(dsaGraphService.detectDocumentCircularSourcing(citationGraph));
    }
}
