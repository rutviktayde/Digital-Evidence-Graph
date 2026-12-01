package com.digital.evidencegraph.controller;

import com.digital.evidencegraph.dm.*;
import com.digital.evidencegraph.model.Entity;
import com.digital.evidencegraph.model.Relationship;
import com.digital.evidencegraph.repository.Repositories.EntityRepository;
import com.digital.evidencegraph.repository.Repositories.RelationshipRepository;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/logic-lab")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class LogicLabController {

    private final TransitivityEngine transitivityEngine;
    private final RelationAnalyzer relationAnalyzer;
    private final HasseDiagramGenerator hasseGenerator;
    private final TautologyChecker tautologyChecker;
    private final CombinatoricsEngine combinatoricsEngine;

    private final EntityRepository entityRepo;
    private final RelationshipRepository relRepo;

    @GetMapping("/transitivity/{projectId}")
    public ResponseEntity<TransitivityEngine.TransitivityResult> getProjectTransitivity(@PathVariable String projectId) {
        List<Entity> entities = entityRepo.findByProjectId(projectId);
        List<Relationship> relationships = relRepo.findByProjectId(projectId);

        List<String> nodeLabels = entities.stream()
                .map(Entity::getCanonicalName)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<String, String> idToName = new HashMap<>();
        entities.forEach(e -> {
            if (e.getId() != null && e.getCanonicalName() != null) {
                idToName.put(e.getId(), e.getCanonicalName());
            }
        });

        List<Map.Entry<String, String>> edges = new ArrayList<>();
        for (Relationship r : relationships) {
            if (r.getFrom() != null && r.getTo() != null) {
                String fromName = idToName.get(r.getFrom().getId());
                String toName = idToName.get(r.getTo().getId());
                if (fromName != null && toName != null) {
                    edges.add(Map.entry(fromName, toName));
                }
            }
        }

        return ResponseEntity.ok(transitivityEngine.computeTransitiveClosure(nodeLabels, edges));
    }

    @GetMapping("/relations/{projectId}")
    public ResponseEntity<RelationAnalyzer.RelationAnalysisResult> getRelationProperties(@PathVariable String projectId) {
        List<Entity> entities = entityRepo.findByProjectId(projectId);
        List<Relationship> relationships = relRepo.findByProjectId(projectId);

        List<String> nodeLabels = entities.stream()
                .map(Entity::getCanonicalName)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<String, String> idToName = new HashMap<>();
        entities.forEach(e -> {
            if (e.getId() != null && e.getCanonicalName() != null) {
                idToName.put(e.getId(), e.getCanonicalName());
            }
        });

        Set<String> relationPairs = new HashSet<>();
        for (Relationship r : relationships) {
            if (r.getFrom() != null && r.getTo() != null) {
                String fromName = idToName.get(r.getFrom().getId());
                String toName = idToName.get(r.getTo().getId());
                if (fromName != null && toName != null) {
                    relationPairs.add(fromName + "->" + toName);
                }
            }
        }

        return ResponseEntity.ok(relationAnalyzer.analyzeRelation(nodeLabels, relationPairs));
    }

    @GetMapping("/hasse/{projectId}")
    public ResponseEntity<HasseDiagramGenerator.HasseDiagramResult> getHasseDiagram(@PathVariable String projectId) {
        List<Entity> entities = entityRepo.findByProjectId(projectId);
        List<Relationship> relationships = relRepo.findByProjectId(projectId);

        List<String> nodeLabels = entities.stream()
                .map(Entity::getCanonicalName)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<String, String> idToName = new HashMap<>();
        entities.forEach(e -> {
            if (e.getId() != null && e.getCanonicalName() != null) {
                idToName.put(e.getId(), e.getCanonicalName());
            }
        });

        Set<String> relationPairs = new HashSet<>();
        for (Relationship r : relationships) {
            if (r.getFrom() != null && r.getTo() != null) {
                String fromName = idToName.get(r.getFrom().getId());
                String toName = idToName.get(r.getTo().getId());
                if (fromName != null && toName != null) {
                    relationPairs.add(fromName + "->" + toName);
                }
            }
        }

        return ResponseEntity.ok(hasseGenerator.generateHasseDiagram(nodeLabels, relationPairs));
    }

    @Data
    public static class TautologyRequest {
        private String expression;
    }

    @PostMapping("/tautology")
    public ResponseEntity<TautologyChecker.TruthTableResult> evaluateTautology(@RequestBody TautologyRequest req) {
        return ResponseEntity.ok(tautologyChecker.evaluateExpression(req.getExpression()));
    }

    @Data
    public static class CombinatoricsRequest {
        private List<String> items;
        private int r;
        private int sampleLimit = 25;
    }

    @PostMapping("/combinatorics")
    public ResponseEntity<CombinatoricsEngine.CombinatoricsResult> evaluateCombinatorics(@RequestBody CombinatoricsRequest req) {
        List<String> items = req.getItems() != null ? req.getItems() : List.of("Doc1", "Doc2", "Doc3", "ClaimA", "ClaimB");
        int r = req.getR() > 0 ? req.getR() : 2;
        int limit = req.getSampleLimit() > 0 ? req.getSampleLimit() : 25;
        return ResponseEntity.ok(combinatoricsEngine.evaluate(items, r, limit));
    }
}
