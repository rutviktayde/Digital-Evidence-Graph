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
    private final EvidenceRepository evidenceRepo;
    private final EvidenceFragmentRepository evidenceFragmentRepo;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class GraphNodePayload {
        private String id;
        private String label;
        private String kind;
        private String type;
        private String shape;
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
        private String evidenceStatus;
        private List<String> supportingClaimIds;
        private List<String> evidenceFragmentIds;
        private List<String> sourceDocumentIds;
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

        List<DocumentMetadata> docs = safeList(docRepo.findByProjectIdAndDeletedAtIsNull(projectId));
        List<Entity> entities = safeList(entityRepo.findByProjectId(projectId));
        List<Claim> claims = safeList(claimRepo.findByProjectId(projectId));
        List<Relationship> relationships = safeList(relRepo.findByProjectId(projectId));
        List<Conflict> conflicts = safeList(conflictRepo.findByProjectId(projectId));

        // Batch-load evidence & fragments to avoid N+1 database queries on large real graphs
        Map<String, List<Evidence>> evidenceByClaimId = new HashMap<>();
        List<Evidence> projectEvidences = evidenceRepo.findByProjectId(projectId);
        if (projectEvidences != null) {
            for (Evidence ev : projectEvidences) {
                if (ev.getClaimId() != null) {
                    evidenceByClaimId.computeIfAbsent(ev.getClaimId(), k -> new ArrayList<>()).add(ev);
                }
            }
        }
        Map<String, EvidenceFragment> fragmentById = new HashMap<>();
        List<EvidenceFragment> projectFragments = evidenceFragmentRepo.findByProjectId(projectId);
        if (projectFragments != null) {
            for (EvidenceFragment frag : projectFragments) {
                if (frag.getId() != null) {
                    fragmentById.put(frag.getId(), frag);
                }
            }
        }

        List<GraphNodePayload> nodes = new ArrayList<>();
        List<GraphEdgePayload> edges = new ArrayList<>();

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
                    .shape("cylinder")
                    .metrics(docMetrics)
                    .build());
        }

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

        Map<String, Entity> entitiesById = new HashMap<>();
        for (Entity entity : entities) {
            if (entity.getId() != null) entitiesById.put(entity.getId(), entity);
        }
        Map<String, Claim> claimsById = new HashMap<>();
        for (Claim claim : claims) {
            if (claim.getId() != null) claimsById.put(claim.getId(), claim);
        }
        Set<String> contradictedClaimIds = new HashSet<>();
        for (Conflict conflict : conflicts) {
            if ("DISMISSED".equalsIgnoreCase(conflict.getStatus())) continue;
            if (conflict.getClaimAId() != null) contradictedClaimIds.add(conflict.getClaimAId());
            if (conflict.getClaimBId() != null) contradictedClaimIds.add(conflict.getClaimBId());
        }

        for (Relationship r : relationships) {
            if (r.getFrom() == null || r.getTo() == null
                    || !"ENTITY".equals(r.getFrom().getKind()) || !"ENTITY".equals(r.getTo().getKind())
                    || !entitiesById.containsKey(r.getFrom().getId()) || !entitiesById.containsKey(r.getTo().getId())) continue;

            List<String> supportingClaims = new ArrayList<>();
            LinkedHashSet<String> evidenceFragmentIds = new LinkedHashSet<>();
            LinkedHashSet<String> sourceDocumentIds = new LinkedHashSet<>();
            boolean hasVerifiedEvidence = false;
            boolean contradicted = false;
            List<String> candidateClaimIds = r.getSupportingClaimIds() != null ? r.getSupportingClaimIds() : List.of();
            for (String claimId : candidateClaimIds) {
                Claim claim = claimsById.get(claimId);
                if (claim == null || !Objects.equals(claim.getSubjectId(), r.getFrom().getId())
                        || !Objects.equals(claim.getObjectId(), r.getTo().getId())
                        || !Objects.equals(claim.getPredicate(), r.getType())) continue;
                supportingClaims.add(claimId);
                if (claim.getDocumentId() != null) sourceDocumentIds.add(claim.getDocumentId());
                contradicted |= contradictedClaimIds.contains(claimId);

                if (!"VERIFIED".equals(claim.getEvidenceStatus()) || claim.getSpan() == null) continue;
                List<String> claimFragmentIds = claim.getEvidenceFragmentIds() != null ? claim.getEvidenceFragmentIds() : List.of();
                List<Evidence> claimEvidences = evidenceByClaimId.containsKey(claimId)
                        ? evidenceByClaimId.get(claimId)
                        : safeList(evidenceRepo.findByClaimId(claimId));
                for (Evidence evidence : claimEvidences) {
                    String fragmentId = evidence.getEvidenceFragmentId();
                    if (!"SUPPORTS".equals(evidence.getKind()) || fragmentId == null
                            || !Objects.equals(evidence.getProjectId(), projectId)
                            || !Objects.equals(evidence.getDocumentId(), claim.getDocumentId())
                            || !Objects.equals(evidence.getChunkId(), claim.getChunkId())
                            || !claimFragmentIds.contains(fragmentId)) continue;
                    EvidenceFragment fragment = fragmentById.containsKey(fragmentId)
                            ? fragmentById.get(fragmentId)
                            : evidenceFragmentRepo.findById(fragmentId).orElse(null);
                    if (fragment == null || !Objects.equals(fragment.getProjectId(), projectId)
                            || !Objects.equals(fragment.getDocumentId(), claim.getDocumentId())
                            || !Objects.equals(fragment.getChunkId(), claim.getChunkId())
                            || fragment.getCharStart() < 0 || fragment.getCharEnd() <= fragment.getCharStart()
                            || claim.getSpan().getStart() != fragment.getCharStart()
                            || claim.getSpan().getEnd() != fragment.getCharEnd()
                            || !Objects.equals(fragment.getText(), evidence.getExcerpt())
                            || !Objects.equals(fragment.getText(), claim.getText())) continue;
                    evidenceFragmentIds.add(fragmentId);
                    hasVerifiedEvidence = true;
                }
            }
            if (supportingClaims.isEmpty()) continue;

            String evidenceStatus = contradicted ? "CONTRADICTED"
                    : "INFERRED".equals(r.getDerivation()) ? "INFERRED"
                    : hasVerifiedEvidence ? "VERIFIED" : "UNVERIFIED";
            edges.add(GraphEdgePayload.builder()
                    .id(r.getId() != null ? r.getId() : UUID.randomUUID().toString())
                    .from("ent_" + r.getFrom().getId())
                    .to("ent_" + r.getTo().getId())
                    .label(r.getType())
                    .weight(r.getWeight())
                    .confidence(r.getConfidence())
                    .evidenceStatus(evidenceStatus)
                    .supportingClaimIds(supportingClaims)
                    .evidenceFragmentIds(new ArrayList<>(evidenceFragmentIds))
                    .sourceDocumentIds(new ArrayList<>(sourceDocumentIds))
                    .build());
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

    private <T> List<T> safeList(List<T> input) {
        return input != null ? input : Collections.emptyList();
    }
}
