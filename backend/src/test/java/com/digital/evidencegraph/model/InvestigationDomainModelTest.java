package com.digital.evidencegraph.model;

import com.digital.evidencegraph.repository.Repositories.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class InvestigationDomainModelTest {

    @Test
    void entityModel_preservesLegacyDefaultsAndSupportsInvestigationMetadata() {
        Entity legacy = new Entity();
        assertEquals("OTHER", legacy.getType());
        assertNotNull(legacy.getAliases());
        assertNotNull(legacy.getResolutionHistory());
        assertNotNull(legacy.getDocumentContributions());
        assertNotNull(legacy.getClaimIds());
        assertNotNull(legacy.getEvidenceFragmentIds());
        assertNotNull(legacy.getDocumentIds());

        Entity.ResolutionDecision decision = Entity.ResolutionDecision.builder()
                .surfaceText("J. Smith")
                .canonicalName("John Smith")
                .sourceDocumentId("doc-2")
                .chunkId("chunk-3")
                .runId("run-1")
                .strategy("INITIAL_MATCH")
                .confidence(0.88)
                .timestamp(Instant.now())
                .build();

        Entity.DocumentContribution contrib = Entity.DocumentContribution.builder()
                .documentId("doc-1")
                .documentTitle("Report A")
                .mentionCount(5)
                .claimCount(2)
                .fragmentCount(2)
                .relevanceShare(0.5)
                .documentWeight(0.9)
                .build();

        Entity person = Entity.builder()
                .id("ent-1")
                .projectId("proj-1")
                .canonicalName("John Smith")
                .type("PERSON")
                .description("Operations lead referenced across witness and asset records")
                .aliases(List.of("J. Smith", "Mr. Smith"))
                .extractionConfidence(0.92)
                .resolutionConfidence(0.88)
                .firstObservedAt("2024-03-10T10:00:00")
                .lastObservedAt("2024-03-10T10:20:00")
                .claimIds(List.of("claim-1"))
                .evidenceFragmentIds(List.of("frag-1"))
                .documentIds(List.of("doc-1", "doc-2"))
                .resolutionHistory(List.of(decision))
                .documentContributions(Map.of("doc-1", contrib))
                .build();

        assertEquals("PERSON", person.getType());
        assertEquals(0.92, person.getExtractionConfidence());
        assertEquals(0.88, person.getResolutionConfidence());
        assertEquals(1, person.getResolutionHistory().size());
        assertEquals("INITIAL_MATCH", person.getResolutionHistory().get(0).getStrategy());
        assertEquals(5, person.getDocumentContributions().get("doc-1").getMentionCount());
    }

    @Test
    void claimRelationshipAndConflictModels_supportProvenanceCorroborationAndApproximateTime() {
        Claim.ClaimTime approxTime = Claim.ClaimTime.builder()
                .start("10:20")
                .precision("APPROXIMATE")
                .approximate(true)
                .raw("approximately 10:20 AM")
                .build();

        Claim claim = Claim.builder()
                .id("claim-1")
                .projectId("proj-1")
                .subjectId("ent-john")
                .subjectName("John Smith")
                .predicate("TRANSFERRED")
                .objectId("ent-equip")
                .objectName("Equipment")
                .location("Room B-204")
                .locationEntityId("ent-room")
                .polarity("UNCERTAIN")
                .time(approxTime)
                .build();

        assertEquals("UNCERTAIN", claim.getPolarity());
        assertTrue(claim.getTime().isApproximate());
        assertEquals("ent-room", claim.getLocationEntityId());

        Relationship rel = Relationship.builder()
                .id("rel-1")
                .projectId("proj-1")
                .from(new Relationship.NodeReference("ENTITY", "ent-john"))
                .to(new Relationship.NodeReference("ENTITY", "ent-locx"))
                .type("VISITED")
                .corroborationStatus("CORROBORATED")
                .evidenceStatus("VERIFIED")
                .timestamps(List.of("10:00", "10:20"))
                .conflictIds(List.of("conf-1"))
                .explanation("Supported by witness statement and gate log")
                .build();

        assertEquals("CORROBORATED", rel.getCorroborationStatus());
        assertEquals(2, rel.getTimestamps().size());
        assertEquals(List.of("conf-1"), rel.getConflictIds());

        Conflict conflict = Conflict.builder()
                .id("conf-1")
                .projectId("proj-1")
                .claimAId("claim-a")
                .claimBId("claim-b")
                .conflictType("LOCATION_OVERLAP")
                .confidence(0.65)
                .approximateTimeInvolvement(true)
                .evidenceFragmentIds(List.of("frag-a", "frag-b"))
                .relevantTimestamps(List.of("10:00", "10:20"))
                .entityIds(List.of("ent-john"))
                .build();

        assertEquals("LOCATION_OVERLAP", conflict.getConflictType());
        assertTrue(conflict.isApproximateTimeInvolvement());
        assertEquals(0.65, conflict.getConfidence());
        assertEquals(2, conflict.getEvidenceFragmentIds().size());
    }

    @Test
    void eventFindingAndFragmentModels_exposeExpectedDefaultsAndRepositories() throws NoSuchMethodException {
        Event event = Event.builder()
                .projectId("proj-1")
                .description("John Smith observed at Location X")
                .participantEntityIds(List.of("ent-john"))
                .locationEntityId("ent-locx")
                .startTime("10:00")
                .build();

        assertEquals("EXACT", event.getTimestampPrecision());
        assertFalse(event.isApproximateTime());
        assertFalse(event.isHasTimelineInconsistency());

        Finding finding = Finding.builder()
                .projectId("proj-1")
                .kind("CORROBORATION")
                .title("Multi-document presence corroboration")
                .explanation("Two independent documents place John Smith at Location X.")
                .limitations("Document B relies on vehicle plate linkage rather than direct visual identification.")
                .recommendedFollowUp("Verify vehicle custody logs between 10:00 AM and 10:20 AM.")
                .build();

        assertEquals("PENDING", finding.getHumanReviewStatus());
        assertEquals("CORROBORATION", finding.getKind());

        EvidenceFragment fragment = EvidenceFragment.builder().text("exact text").build();
        assertEquals("VERIFIED", fragment.getVerificationStatus());

        assertNotNull(EventRepository.class.getMethod("findByProjectIdOrderByStartTimeAsc", String.class));
        assertNotNull(FindingRepository.class.getMethod("findByProjectIdAndKind", String.class, String.class));
        assertNotNull(ClaimRepository.class.getMethod("findByProjectIdAndSubjectId", String.class, String.class));
        assertNotNull(RelationshipRepository.class.getMethod("findByProjectIdAndRunId", String.class, String.class));
        assertNotNull(EvidenceFragmentRepository.class.getMethod("findByDocumentId", String.class));
    }
}
