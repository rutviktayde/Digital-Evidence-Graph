package com.digital.evidencegraph.controller;

import com.digital.evidencegraph.model.*;
import com.digital.evidencegraph.repository.Repositories.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.lang.reflect.Proxy;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class GraphControllerTest {
    private static final String PROJECT = "project-1";
    private static final String SUBJECT = "entity-a";
    private static final String OBJECT = "entity-b";
    private static final String CLAIM = "claim-1";
    private static final String DOCUMENT = "document-1";
    private static final String FRAGMENT = "fragment-1";

    private GraphController controller(List<Relationship> relationships, List<Claim> claims,
                                       List<Evidence> evidence, List<EvidenceFragment> fragments,
                                       List<Conflict> conflicts) {
        return new GraphController(null, null,
                repo(DocumentRepository.class, List.of(), List.of()),
                repo(EntityRepository.class, List.of(entity(SUBJECT), entity(OBJECT)), List.of()),
                repo(ClaimRepository.class, claims, List.of()),
                repo(RelationshipRepository.class, relationships, List.of()),
                repo(ConflictRepository.class, conflicts, List.of()),
                repo(ProjectRepository.class, List.of(), List.of(Project.builder().id(PROJECT).graphVersion(3).build())),
                repo(EvidenceRepository.class, evidence, List.of()),
                repo(EvidenceFragmentRepository.class, fragments, List.of()));
    }

    @Test
    void verifiedRelationshipExposesClaimEvidenceFragmentAndSourceDocument() {
        Claim claim = claim("VERIFIED", List.of(FRAGMENT));
        Evidence evidence = Evidence.builder().projectId(PROJECT).claimId(CLAIM).documentId(DOCUMENT)
                .chunkId("chunk-1").kind("SUPPORTS").excerpt("A acquired B").evidenceFragmentId(FRAGMENT).build();
        EvidenceFragment fragment = EvidenceFragment.builder().id(FRAGMENT).projectId(PROJECT)
                .documentId(DOCUMENT).chunkId("chunk-1").charStart(0).charEnd(12).text("A acquired B").build();

        GraphController.EvidenceGraphResponse body = graph(controller(List.of(relationship("EXTRACTED")), List.of(claim),
                List.of(evidence), List.of(fragment), List.of())).getBody();

        assertNotNull(body);
        assertEquals(1, body.getEdges().size());
        GraphController.GraphEdgePayload edge = body.getEdges().get(0);
        assertEquals("VERIFIED", edge.getEvidenceStatus());
        assertEquals(List.of(CLAIM), edge.getSupportingClaimIds());
        assertEquals(List.of(FRAGMENT), edge.getEvidenceFragmentIds());
        assertEquals(List.of(DOCUMENT), edge.getSourceDocumentIds());
    }

    @Test
    void claimWithoutVerifiedEvidenceIsExposedOnlyAsUnverified() {
        GraphController.EvidenceGraphResponse body = graph(controller(List.of(relationship("EXTRACTED")),
                List.of(claim("UNVERIFIED", List.of())), List.of(), List.of(), List.of())).getBody();
        assertNotNull(body);
        assertEquals(1, body.getEdges().size());
        assertEquals("UNVERIFIED", body.getEdges().get(0).getEvidenceStatus());
        assertTrue(body.getEdges().get(0).getEvidenceFragmentIds().isEmpty());
    }

    @Test
    void relationshipWithoutMatchingClaimIsNotDisplayed() {
        GraphController.EvidenceGraphResponse body = graph(controller(List.of(relationship("EXTRACTED")),
                List.of(), List.of(), List.of(), List.of())).getBody();
        assertNotNull(body);
        assertTrue(body.getEdges().isEmpty());
    }

    @Test
    void graphDistinguishesInferredAndContradictedRelationships() {
        Claim claim = claim("UNVERIFIED", List.of());
        Conflict conflict = Conflict.builder().claimAId(CLAIM).claimBId("claim-2").build();
        GraphController.EvidenceGraphResponse inferred = graph(controller(List.of(relationship("INFERRED")),
                List.of(claim), List.of(), List.of(), List.of())).getBody();
        GraphController.EvidenceGraphResponse contradicted = graph(controller(List.of(relationship("EXTRACTED")),
                List.of(claim), List.of(), List.of(), List.of(conflict))).getBody();
        assertEquals("INFERRED", inferred.getEdges().get(0).getEvidenceStatus());
        assertEquals("CONTRADICTED", contradicted.getEdges().get(0).getEvidenceStatus());
    }

    private static ResponseEntity<GraphController.EvidenceGraphResponse> graph(GraphController controller) {
        return controller.getEvidenceGraph(PROJECT);
    }

    private static Entity entity(String id) {
        return Entity.builder().id(id).projectId(PROJECT).canonicalName(id).build();
    }

    private static Claim claim(String status, List<String> fragmentIds) {
        return Claim.builder().id(CLAIM).projectId(PROJECT).subjectId(SUBJECT).predicate("ACQUIRED")
                .objectId(OBJECT).documentId(DOCUMENT).chunkId("chunk-1").text("A acquired B").evidenceStatus(status)
                .span(Mention.TextSpan.builder().start(0).end(12).build())
                .evidenceFragmentIds(new ArrayList<>(fragmentIds)).build();
    }

    private static Relationship relationship(String derivation) {
        return Relationship.builder().id("relationship-1").projectId(PROJECT)
                .from(new Relationship.NodeReference("ENTITY", SUBJECT))
                .to(new Relationship.NodeReference("ENTITY", OBJECT)).type("ACQUIRED")
                .supportingClaimIds(List.of(CLAIM)).evidenceFragmentIds(List.of(FRAGMENT))
                .documentIds(List.of(DOCUMENT)).derivation(derivation).build();
    }

    @SuppressWarnings("unchecked")
    private static <T> T repo(Class<T> type, List<?> records, List<?> projectRecords) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            String name = method.getName();
            if ("findByProjectIdAndDeletedAtIsNull".equals(name)) return records;
            if ("findByProjectId".equals(name)) return records;
            if ("findByClaimId".equals(name)) return records;
            if ("findById".equals(name)) {
                String id = String.valueOf(args[0]);
                return java.util.stream.Stream.concat(records.stream(), projectRecords.stream())
                        .filter(value -> id.equals(recordId(value))).findFirst();
            }
            return null;
        });
    }

    private static String recordId(Object value) {
        if (value instanceof Project project) return project.getId();
        if (value instanceof EvidenceFragment fragment) return fragment.getId();
        return null;
    }
}
