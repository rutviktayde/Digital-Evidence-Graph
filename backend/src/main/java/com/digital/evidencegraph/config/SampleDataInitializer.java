package com.digital.evidencegraph.config;

import com.digital.evidencegraph.dbms.service.SqlMirrorService;
import com.digital.evidencegraph.model.*;
import com.digital.evidencegraph.oop.rules.ConflictDetector;
import com.digital.evidencegraph.repository.Repositories.*;
import com.digital.evidencegraph.service.GridFsStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

/**
 * Automatically seeds initial demonstration investigation data so the user
 * immediately sees an active Evidence Graph, Logic Lab, and DBMS reports on first load.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SampleDataInitializer implements CommandLineRunner {

    private final ProjectRepository projectRepo;
    private final DocumentRepository docRepo;
    private final ChunkRepository chunkRepo;
    private final EntityRepository entityRepo;
    private final MentionRepository mentionRepo;
    private final ClaimRepository claimRepo;
    private final EvidenceRepository evidenceRepo;
    private final RelationshipRepository relRepo;
    private final ConflictRepository conflictRepo;
    private final RunRepository runRepo;
    private final GridFsStorageService gridFsStorageService;
    private final ConflictDetector conflictDetector;
    private final SqlMirrorService sqlMirrorService;

    @Override
    public void run(String... args) {
        if (projectRepo.count() > 0) {
            log.info("Projects already exist. Skipping demo seeding.");
            return;
        }

        log.info("Seeding initial demonstration investigation project: 'Apollo Corporate Investigation'...");

        // 1. Create Project
        Project project = Project.builder()
                .userId("user_default")
                .name("Apollo Corporate Investigation")
                .description("Cross-document forensic analysis of merger disclosures, executive statements, and regulatory filings.")
                .tags(List.of("mergers-and-acquisitions", "antitrust", "financial-crime"))
                .status("ACTIVE")
                .graphVersion(1)
                .dirty(false)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        Project savedProject = projectRepo.save(project);
        sqlMirrorService.syncProject(savedProject);
        String projectId = savedProject.getId();

        // 2. Documents Content
        String doc1Text = """
                Acme Corporation officially announced the launch of Project Titan on January 15, 2024.
                According to corporate filings in Delaware, CEO John Smith stated that Acme Corporation acquired Nexus Tech for $50 Million to accelerate quantum cloud security.
                The agreement was signed by Chief Executive John Smith and finalized in Dover, Delaware.
                Nexus Tech will operate as a subsidiary of Acme Corporation.
                Project Titan release was scheduled for March 2024.
                Corporate officers confirmed that Acme Corporation employs over 5,000 personnel in California and Delaware.
                """;

        String doc2Text = """
                Nexus Tech confirmed entering into a definitive merger agreement with Acme Corporation in January 2024.
                Chief Operating Officer Dr. Alice Vance confirmed that Nexus Tech agreed to the acquisition.
                However, Dr. Alice Vance denied that Project Titan launch date was scheduled for March 2024, stating instead that Project Titan will launch in October 2024.
                Nexus Tech develops proprietary quantum key distribution algorithms in Boston.
                The merger is subject to regulatory clearance by the Federal Trade Commission.
                CEO John Smith will oversee the transition committee.
                """;

        String doc3Text = """
                The Federal Trade Commission initiated an inquiry into quantum communications market consolidation in Boston and Delaware.
                Acme Corporation submitted confidential documentation regarding the purchase of Nexus Tech.
                Financial records confirmed that Acme Corporation transferred $50 Million to Nexus Tech on February 10, 2024.
                Investigators noted that Dr. Alice Vance was appointed Vice President of Engineering at Acme Corporation.
                Project Titan development milestones were reviewed for antitrust compliance.
                Acme Corporation stated that Project Titan will be deployed across North America.
                """;

        // Store Documents in GridFS & Mongo
        DocumentMetadata d1 = storeDoc(projectId, "Doc1_Acme_Annual_Report.pdf", "PDF", "application/pdf", doc1Text, 24000, 18, 0.95);
        DocumentMetadata d2 = storeDoc(projectId, "Doc2_Nexus_Shareholder_Notice.txt", "TXT", "text/plain", doc2Text, 12000, 4, 0.90);
        DocumentMetadata d3 = storeDoc(projectId, "Doc3_Regulatory_Exhibit.txt", "TXT", "text/plain", doc3Text, 15000, 6, 0.85);

        d2.setCites(List.of(d1.getId()));
        d3.setCites(List.of(d2.getId()));
        docRepo.save(d2);
        docRepo.save(d3);

        // 3. Create Chunks
        Chunk ch1 = storeChunk(projectId, d1.getId(), 1, "Acme Corporation officially announced the launch of Project Titan on January 15, 2024. CEO John Smith confirmed that Acme Corporation acquired Nexus Tech for $50 Million in Delaware.");
        Chunk ch2 = storeChunk(projectId, d2.getId(), 1, "Nexus Tech agreed to the acquisition. However, Dr. Alice Vance denied that Project Titan launch date was scheduled for March 2024, stating instead that Project Titan will launch in October 2024.");
        Chunk ch3 = storeChunk(projectId, d3.getId(), 1, "Financial records confirmed that Acme Corporation transferred $50 Million to Nexus Tech. Dr. Alice Vance was appointed Vice President at Acme Corporation.");

        // 4. Create Entities
        Entity eAcme = storeEntity(projectId, "Acme Corporation", "ORGANIZATION", List.of("Acme Corp", "ACME"), 0.98, 6);
        Entity eNexus = storeEntity(projectId, "Nexus Tech", "ORGANIZATION", List.of("Nexus Technologies", "Nexus"), 0.95, 5);
        Entity eJohn = storeEntity(projectId, "John Smith", "PERSON", List.of("J. Smith", "CEO Smith"), 0.92, 4);
        Entity eAlice = storeEntity(projectId, "Dr. Alice Vance", "PERSON", List.of("Alice Vance", "A. Vance"), 0.90, 4);
        Entity eTitan = storeEntity(projectId, "Project Titan", "PRODUCT", List.of("Titan"), 0.94, 4);
        Entity eDelaware = storeEntity(projectId, "Delaware", "LOCATION", List.of("Dover"), 0.88, 3);
        Entity eBoston = storeEntity(projectId, "Boston", "LOCATION", Collections.emptyList(), 0.85, 2);

        // 5. Create Claims
        Claim c1 = storeClaim(projectId, d1.getId(), ch1.getId(), eJohn.getId(), "CEO_OF", eAcme.getId(), "John Smith is CEO of Acme Corporation", "POSITIVE", 0.95);
        Claim c2 = storeClaim(projectId, d1.getId(), ch1.getId(), eAcme.getId(), "ACQUIRED", eNexus.getId(), "Acme Corporation acquired Nexus Tech for $50 Million", "POSITIVE", 0.96);
        Claim c3 = storeClaim(projectId, d1.getId(), ch1.getId(), eAcme.getId(), "LAUNCHED", eTitan.getId(), "Acme Corporation launched Project Titan in March 2024", "POSITIVE", 0.92, "2024-03");
        Claim c4 = storeClaim(projectId, d2.getId(), ch2.getId(), eAcme.getId(), "LAUNCHED", eTitan.getId(), "Project Titan launch date was denied for March 2024, scheduled for October 2024", "POSITIVE", 0.89, "2024-10");
        Claim c5 = storeClaim(projectId, d2.getId(), ch2.getId(), eAlice.getId(), "COO_OF", eNexus.getId(), "Dr. Alice Vance is Chief Operating Officer of Nexus Tech", "POSITIVE", 0.94);
        Claim c6 = storeClaim(projectId, d3.getId(), ch3.getId(), eAlice.getId(), "VP_OF", eAcme.getId(), "Dr. Alice Vance was appointed Vice President at Acme Corporation", "POSITIVE", 0.91);

        // 6. Polymorphic Conflicts Detection
        List<Claim> allClaims = List.of(c1, c2, c3, c4, c5, c6);
        List<Conflict> conflicts = conflictDetector.detectConflicts(allClaims, Collections.emptyMap());
        for (Conflict cf : conflicts) {
            conflictRepo.save(cf);
            sqlMirrorService.syncConflict(cf);
        }

        // 7. Graph Relationships
        storeRel(projectId, eJohn.getId(), eAcme.getId(), "CEO_OF", 0.95);
        storeRel(projectId, eAcme.getId(), eNexus.getId(), "ACQUIRED", 0.96);
        storeRel(projectId, eAcme.getId(), eTitan.getId(), "PRODUCED", 0.92);
        storeRel(projectId, eAlice.getId(), eNexus.getId(), "COO_OF", 0.94);
        storeRel(projectId, eAlice.getId(), eAcme.getId(), "VP_OF", 0.91);
        storeRel(projectId, eAcme.getId(), eDelaware.getId(), "REGISTERED_IN", 0.88);
        storeRel(projectId, eNexus.getId(), eBoston.getId(), "OPERATES_IN", 0.85);

        // 8. Run Audit
        Run initialRun = Run.builder()
                .projectId(projectId)
                .userId("user_default")
                .trigger("INITIAL")
                .documentIds(List.of(d1.getId(), d2.getId(), d3.getId()))
                .status("COMPLETED")
                .startedAt(Instant.now().minusSeconds(60))
                .finishedAt(Instant.now())
                .counters(Run.RunCounters.builder()
                        .chunks(3)
                        .entities(7)
                        .claims(6)
                        .conflicts(conflicts.size())
                        .build())
                .build();
        runRepo.save(initialRun);

        // Update Project Stats
        savedProject.setStats(Project.ProjectStats.builder()
                .documents(3)
                .entities(7)
                .claims(6)
                .conflicts(conflicts.size())
                .build());
        projectRepo.save(savedProject);
        sqlMirrorService.syncProject(savedProject);

        log.info("Demo investigation project successfully initialized with 3 documents, 7 entities, 6 claims, and {} conflicts!", conflicts.size());
    }

    private DocumentMetadata storeDoc(String projectId, String title, String format, String mime, String content, long size, int pages, double weight) {
        String gridfsId = gridFsStorageService.storeFile(
                new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)),
                title, mime, Map.of("projectId", projectId, "format", format)
        );

        DocumentMetadata doc = DocumentMetadata.builder()
                .projectId(projectId)
                .title(title)
                .originalName(title)
                .format(format)
                .mime(mime)
                .sizeBytes(size)
                .pageCount(pages)
                .sha256(UUID.randomUUID().toString())
                .file(new DocumentMetadata.GridFsRef("fs", gridfsId))
                .status("ANALYZED")
                .userWeight(weight)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();

        DocumentMetadata saved = docRepo.save(doc);
        sqlMirrorService.syncDocument(saved);
        return saved;
    }

    private Chunk storeChunk(String projectId, String docId, int seq, String text) {
        Chunk chunk = Chunk.builder()
                .projectId(projectId)
                .documentId(docId)
                .seq(seq)
                .kind("PARAGRAPH")
                .text(text)
                .charCount(text.length())
                .build();
        return chunkRepo.save(chunk);
    }

    private Entity storeEntity(String projectId, String name, String type, List<String> aliases, double conf, int degree) {
        Entity entity = Entity.builder()
                .projectId(projectId)
                .canonicalName(name)
                .type(type)
                .aliases(aliases)
                .origin("AI")
                .locked(false)
                .metrics(Entity.EntityMetrics.builder()
                        .mentionCount(3)
                        .documentCount(2)
                        .avgConfidence(conf)
                        .aggregatedConfidence(conf)
                        .degree(degree)
                        .updatedAt(Instant.now())
                        .build())
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        Entity saved = entityRepo.save(entity);
        sqlMirrorService.syncEntity(saved);
        return saved;
    }

    private Claim storeClaim(String projectId, String docId, String chunkId, String subjId, String pred, String objId, String text, String pol, double conf) {
        return storeClaim(projectId, docId, chunkId, subjId, pred, objId, text, pol, conf, null);
    }

    private Claim storeClaim(String projectId, String docId, String chunkId, String subjId, String pred, String objId, String text, String pol, double conf, String dateStr) {
        Claim claim = Claim.builder()
                .projectId(projectId)
                .documentId(docId)
                .chunkId(chunkId)
                .subjectId(subjId)
                .predicate(pred)
                .objectId(objId)
                .text(text)
                .polarity(pol)
                .confidence(conf)
                .time(dateStr != null ? new Claim.ClaimTime(dateStr, null, "MONTH", dateStr) : new Claim.ClaimTime())
                .origin("AI")
                .locked(false)
                .build();
        Claim saved = claimRepo.save(claim);
        sqlMirrorService.syncClaim(saved);
        return saved;
    }

    private void storeRel(String projectId, String fromId, String toId, String type, double conf) {
        Relationship rel = Relationship.builder()
                .projectId(projectId)
                .from(new Relationship.NodeReference("ENTITY", fromId))
                .to(new Relationship.NodeReference("ENTITY", toId))
                .type(type)
                .confidence(conf)
                .weight(Math.max(0.05, 1.0 - conf))
                .derivation("EXTRACTED")
                .build();
        relRepo.save(rel);
        sqlMirrorService.syncRelationship(rel);
    }
}
