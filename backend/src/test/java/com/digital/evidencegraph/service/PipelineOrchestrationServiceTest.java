package com.digital.evidencegraph.service;

import com.digital.evidencegraph.dbms.engine.RelationalDatabase;
import com.digital.evidencegraph.dbms.service.SqlMirrorService;
import com.digital.evidencegraph.model.*;
import com.digital.evidencegraph.oop.rules.ConflictDetector;
import com.digital.evidencegraph.repository.Repositories.*;
import com.mongodb.client.gridfs.model.GridFSFile;
import org.bson.BsonObjectId;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.data.mongodb.gridfs.GridFsResource;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class PipelineOrchestrationServiceTest {

    private ProjectRepository projectRepo;
    private DocumentRepository docRepo;
    private ChunkRepository chunkRepo;
    private EntityRepository entityRepo;
    private MentionRepository mentionRepo;
    private ClaimRepository claimRepo;
    private EvidenceRepository evidenceRepo;
    private RelationshipRepository relRepo;
    private ConflictRepository conflictRepo;
    private RunRepository runRepo;
    private ExtractionTraceRepository traceRepo;
    private EvidenceFragmentRepository evidenceFragmentRepo;
    private EvidenceFragmentService evidenceFragmentService;
    private GridFsStorageService gridFsStorageService;
    private ConflictDetector conflictDetector;
    private SqlMirrorService sqlMirrorService;
    private AuthService authService;

    // In-memory data store for the test proxies
    private final Map<String, Project> projects = new HashMap<>();
    private final Map<String, DocumentMetadata> documents = new HashMap<>();
    private final List<Chunk> savedChunks = new ArrayList<>();
    private final List<Entity> savedEntities = new ArrayList<>();
    private final List<Mention> savedMentions = new ArrayList<>();
    private final List<Claim> savedClaims = new ArrayList<>();
    private final List<Evidence> savedEvidences = new ArrayList<>();
    private final List<Relationship> savedRelationships = new ArrayList<>();
    private final List<Conflict> savedConflicts = new ArrayList<>();
    private final List<Run> savedRuns = new ArrayList<>();
    private final List<ExtractionTrace> savedTraces = new ArrayList<>();
    private final List<EvidenceFragment> savedFragments = new ArrayList<>();

    private final AtomicInteger idGen = new AtomicInteger(100);
    private Map<String, Object> mockExtractionResult;
    private boolean simulateFailureOnClaimSave = false;

    @SuppressWarnings("unchecked")
    private <T> T createRepoProxy(Class<T> repoInterface) {
        return (T) Proxy.newProxyInstance(
                repoInterface.getClassLoader(),
                new Class<?>[]{repoInterface},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("save".equals(name) && args.length == 1) {
                        Object entity = args[0];
                        assignIdIfPossible(entity);
                        recordSavedEntity(entity);
                        return entity;
                    }
                    if ("findById".equals(name) && args.length == 1) {
                        String id = (String) args[0];
                        if (repoInterface == ProjectRepository.class) {
                            return Optional.ofNullable(projects.get(id));
                        }
                        if (repoInterface == DocumentRepository.class) {
                            return Optional.ofNullable(documents.get(id));
                        }
                    }
                    if ("findByProjectIdAndDeletedAtIsNull".equals(name)) {
                        return new ArrayList<>(documents.values());
                    }
                    if ("findAllById".equals(name)) {
                        return new ArrayList<>(documents.values());
                    }
                    if ("findByProjectId".equals(name)) {
                        if (repoInterface == EntityRepository.class) {
                            return new ArrayList<>(savedEntities);
                        }
                        if (repoInterface == ClaimRepository.class) {
                            return new ArrayList<>(savedClaims);
                        }
                    }
                    if ("deleteByProjectId".equals(name) || "deleteByProjectIdAndRunId".equals(name)) {
                        if (repoInterface == RelationshipRepository.class) {
                            if ("deleteByProjectIdAndRunId".equals(name) && args.length == 2) {
                                String rId = (String) args[1];
                                savedRelationships.removeIf(r -> Objects.equals(r.getRunId(), rId));
                            } else {
                                savedRelationships.clear();
                            }
                        }
                        return null;
                    }
                    if ("findByProjectIdAndRunIdAndDocumentIdAndChunkIdAndCharStartAndCharEnd".equals(name)) {
                        String projId = (String) args[0];
                        String runId = (String) args[1];
                        String docId = (String) args[2];
                        String chunkId = (String) args[3];
                        int start = (int) args[4];
                        int end = (int) args[5];
                        return savedFragments.stream()
                                .filter(f -> Objects.equals(f.getProjectId(), projId)
                                        && Objects.equals(f.getRunId(), runId)
                                        && Objects.equals(f.getDocumentId(), docId)
                                        && Objects.equals(f.getChunkId(), chunkId)
                                        && f.getCharStart() == start
                                        && f.getCharEnd() == end)
                                .findFirst();
                    }
                    if ("countByRunId".equals(name) && args.length == 1) {
                        String runId = (String) args[0];
                        return savedFragments.stream().filter(f -> java.util.Objects.equals(f.getRunId(), runId)).count();
                    }
                    return null;
                }
        );
    }

    private void assignIdIfPossible(Object entity) {
        try {
            var getMethod = entity.getClass().getMethod("getId");
            var setMethod = entity.getClass().getMethod("setId", String.class);
            if (getMethod.invoke(entity) == null) {
                setMethod.invoke(entity, "id_" + idGen.incrementAndGet());
            }
        } catch (Exception ignored) {
        }
    }

    private void recordSavedEntity(Object entity) {
        if (entity instanceof Project p) {
            projects.put(p.getId(), p);
        } else if (entity instanceof DocumentMetadata d) {
            documents.put(d.getId(), d);
        } else if (entity instanceof Chunk c) {
            savedChunks.removeIf(existing -> Objects.equals(existing.getId(), c.getId()));
            savedChunks.add(c);
        } else if (entity instanceof Entity e) {
            savedEntities.removeIf(existing -> Objects.equals(existing.getId(), e.getId()));
            savedEntities.add(e);
        } else if (entity instanceof Mention m) {
            savedMentions.removeIf(existing -> Objects.equals(existing.getId(), m.getId()));
            savedMentions.add(m);
        } else if (entity instanceof Claim cl) {
            if (simulateFailureOnClaimSave) {
                throw new RuntimeException("Simulated database failure during claim persistence");
            }
            savedClaims.removeIf(existing -> Objects.equals(existing.getId(), cl.getId()));
            savedClaims.add(cl);
        } else if (entity instanceof Evidence ev) {
            savedEvidences.removeIf(existing -> Objects.equals(existing.getId(), ev.getId()));
            savedEvidences.add(ev);
        } else if (entity instanceof Relationship r) {
            savedRelationships.removeIf(existing -> Objects.equals(existing.getId(), r.getId()));
            savedRelationships.add(r);
        } else if (entity instanceof Conflict cf) {
            savedConflicts.removeIf(existing -> Objects.equals(existing.getId(), cf.getId()));
            savedConflicts.add(cf);
        } else if (entity instanceof Run r) {
            savedRuns.removeIf(existing -> Objects.equals(existing.getId(), r.getId()));
            savedRuns.add(r);
        } else if (entity instanceof ExtractionTrace t) {
            savedTraces.removeIf(existing -> Objects.equals(existing.getId(), t.getId()));
            savedTraces.add(t);
        } else if (entity instanceof EvidenceFragment f) {
            savedFragments.removeIf(existing -> Objects.equals(existing.getId(), f.getId()));
            savedFragments.add(f);
        }
    }

    @BeforeEach
    void setUp() {
        projects.clear();
        documents.clear();
        savedChunks.clear();
        savedEntities.clear();
        savedMentions.clear();
        savedClaims.clear();
        savedEvidences.clear();
        savedRelationships.clear();
        savedConflicts.clear();
        savedRuns.clear();
        savedTraces.clear();
        savedFragments.clear();
        simulateFailureOnClaimSave = false;

        projectRepo = createRepoProxy(ProjectRepository.class);
        docRepo = createRepoProxy(DocumentRepository.class);
        chunkRepo = createRepoProxy(ChunkRepository.class);
        entityRepo = createRepoProxy(EntityRepository.class);
        mentionRepo = createRepoProxy(MentionRepository.class);
        claimRepo = createRepoProxy(ClaimRepository.class);
        evidenceRepo = createRepoProxy(EvidenceRepository.class);
        relRepo = createRepoProxy(RelationshipRepository.class);
        conflictRepo = createRepoProxy(ConflictRepository.class);
        runRepo = createRepoProxy(RunRepository.class);
        traceRepo = createRepoProxy(ExtractionTraceRepository.class);
        evidenceFragmentRepo = createRepoProxy(EvidenceFragmentRepository.class);

        evidenceFragmentService = new EvidenceFragmentService(evidenceFragmentRepo);
        conflictDetector = new ConflictDetector(Collections.emptyList());
        sqlMirrorService = new SqlMirrorService(new RelationalDatabase());

        authService = new AuthService(null, null, null, null, null, null, null, null) {
            @Override
            public void syncUserProjectDataEntities(String userId, String projectId, String projectName, String projectDesc, int graphVersion) {
                // no-op in unit tests
            }
        };

        gridFsStorageService = new GridFsStorageService(null) {
            @Override
            public GridFsResource getFile(String gridfsId) {
                GridFSFile file = new GridFSFile(
                        new BsonObjectId(new ObjectId()),
                        "report.txt",
                        100L,
                        1024,
                        new Date(),
                        new Document()
                );
                return new GridFsResource(file, new ByteArrayInputStream("Acme Corporation launched Project Titan.".getBytes(StandardCharsets.UTF_8)));
            }
        };

        // Seed project and document
        Project proj = Project.builder()
                .id("proj-101")
                .userId("user-1")
                .name("Test Project")
                .status("DRAFT")
                .graphVersion(1)
                .build();
        projects.put(proj.getId(), proj);

        DocumentMetadata doc = DocumentMetadata.builder()
                .id("doc-101")
                .projectId(proj.getId())
                .title("report.txt")
                .originalName("report.txt")
                .status("PENDING")
                .file(DocumentMetadata.GridFsRef.builder().gridfsId("grid-101").build())
                .build();
        documents.put(doc.getId(), doc);
    }

    private PipelineOrchestrationService createServiceWithMockExtraction() {
        return new PipelineOrchestrationService(
                projectRepo, docRepo, chunkRepo, entityRepo, mentionRepo,
                claimRepo, evidenceRepo, relRepo, conflictRepo, runRepo,
                traceRepo, evidenceFragmentRepo, evidenceFragmentService,
                gridFsStorageService, conflictDetector, sqlMirrorService, authService
        ) {
            @Override
            protected Map<String, Object> callExtractionService(String filename, byte[] fileBytes, String mime) {
                if (mockExtractionResult != null) {
                    return mockExtractionResult;
                }
                return super.callExtractionService(filename, fileBytes, mime);
            }
        };
    }

    @Test
    void testEvidenceFragmentLinking_validOffsets_linksClaimAndEvidence() {
        String chunkText = "Acme Corporation launched Project Titan.";
        String exactSpan = "Acme Corporation launched Project Titan"; // 0 to 39
        mockExtractionResult = Map.of(
                "chunks", List.of(Map.of(
                        "seq", 1,
                        "text", chunkText,
                        "kind", "PARAGRAPH"
                )),
                "extractions", List.of(Map.of(
                        "seq", 1,
                        "entities", List.of(Map.of("name", "Acme Corporation", "type", "ORGANIZATION"), Map.of("name", "Project Titan", "type", "PRODUCT")),
                        "claims", List.of(Map.of(
                                "subject", "Acme Corporation",
                                "predicate", "LAUNCHED",
                                "object", "Project Titan",
                                "exact_span", exactSpan,
                                "span", Map.of("start", 0, "end", 39)
                        )),
                        "trace", Map.of("extractionMethod", "OLLAMA", "parsed", true)
                ))
        );

        PipelineOrchestrationService service = createServiceWithMockExtraction();
        Run run = service.executePipeline("proj-101", "MANUAL", List.of("doc-101"));

        assertEquals("COMPLETED", run.getStatus());
        assertEquals(1, savedFragments.size());
        EvidenceFragment fragment = savedFragments.get(0);
        assertNotNull(fragment.getId());
        assertEquals(0, fragment.getCharStart());
        assertEquals(39, fragment.getCharEnd());

        assertEquals(1, savedClaims.size());
        Claim claim = savedClaims.get(0);
        assertNotNull(claim.getEvidenceFragmentIds());
        assertTrue(claim.getEvidenceFragmentIds().contains(fragment.getId()));

        assertEquals(1, savedEvidences.size());
        Evidence evidence = savedEvidences.get(0);
        assertEquals(fragment.getId(), evidence.getEvidenceFragmentId());
        assertEquals("VERIFIED", claim.getEvidenceStatus());
        assertEquals(0, claim.getSpan().getStart());
        assertEquals(39, claim.getSpan().getEnd());
        assertEquals(1, savedRelationships.size());
        assertEquals(List.of(claim.getId()), savedRelationships.get(0).getSupportingClaimIds());
        assertEquals(List.of(fragment.getId()), savedRelationships.get(0).getEvidenceFragmentIds());
        assertEquals("VERIFIED", savedRelationships.get(0).getEvidenceStatus());
    }

    @Test
    void testEvidenceFragmentLinking_invalidOffsets_producesNoFragmentLinking() {
        String chunkText = "Acme Corporation launched Project Titan.";
        mockExtractionResult = Map.of(
                "chunks", List.of(Map.of(
                        "seq", 1,
                        "text", chunkText,
                        "kind", "PARAGRAPH"
                )),
                "extractions", List.of(Map.of(
                        "seq", 1,
                        "entities", List.of(Map.of("name", "Acme Corporation", "type", "ORGANIZATION"), Map.of("name", "Project Titan", "type", "PRODUCT")),
                        "claims", List.of(Map.of(
                                "subject", "Acme Corporation",
                                "predicate", "LAUNCHED",
                                "object", "Project Titan",
                                "exact_span", "Mismatch Text",
                                "span", Map.of("start", 0, "end", 39) // substring(0,39) does not match "Mismatch Text"
                        )),
                        "trace", Map.of("extractionMethod", "HEURISTIC", "parsed", false)
                ))
        );

        PipelineOrchestrationService service = createServiceWithMockExtraction();
        Run run = service.executePipeline("proj-101", "MANUAL", List.of("doc-101"));

        assertEquals("COMPLETED", run.getStatus());
        assertEquals(0, savedFragments.size());

        assertEquals(1, savedClaims.size());
        Claim claim = savedClaims.get(0);
        assertTrue(claim.getEvidenceFragmentIds().isEmpty());
        assertEquals("UNVERIFIED", claim.getEvidenceStatus());

        assertTrue(savedEvidences.isEmpty(), "An unverified span must not create supporting evidence");
        assertEquals(1, savedRelationships.size());
        assertEquals("UNVERIFIED", savedRelationships.get(0).getEvidenceStatus());
    }

    @Test
    void unresolvedSubjectDoesNotCreateEntityRelationship() {
        mockExtractionResult = Map.of(
                "chunks", List.of(Map.of("seq", 1, "text", "Acme Corporation launched Project Titan.")),
                "extractions", List.of(Map.of("seq", 1,
                        "entities", List.of(Map.of("name", "Project Titan", "type", "PRODUCT")),
                        "claims", List.of(Map.of("subject", "Unknown Company", "predicate", "LAUNCHED", "object", "Project Titan", "exact_span", "unverified")))));
        Run run = createServiceWithMockExtraction().executePipeline("proj-101", "MANUAL", List.of("doc-101"));
        assertEquals("COMPLETED", run.getStatus());
        assertNull(savedClaims.get(0).getSubjectId());
        assertTrue(savedRelationships.isEmpty());
    }

    @Test
    void unresolvedObjectDoesNotCreateEntityRelationship() {
        mockExtractionResult = Map.of(
                "chunks", List.of(Map.of("seq", 1, "text", "Acme Corporation launched Project Titan.")),
                "extractions", List.of(Map.of("seq", 1,
                        "entities", List.of(Map.of("name", "Acme Corporation", "type", "ORGANIZATION")),
                        "claims", List.of(Map.of("subject", "Acme Corporation", "predicate", "LAUNCHED", "object", "Unknown Product", "exact_span", "unverified")))));
        Run run = createServiceWithMockExtraction().executePipeline("proj-101", "MANUAL", List.of("doc-101"));
        assertEquals("COMPLETED", run.getStatus());
        assertNull(savedClaims.get(0).getObjectId());
        assertTrue(savedRelationships.isEmpty());
    }

    @Test
    void testExtractionTraceProvenance_missingDefaultsToUnknownAndParsedFalse() {
        mockExtractionResult = Map.of(
                "chunks", List.of(Map.of("seq", 1, "text", "Chunk text")),
                "extractions", List.of(Map.of(
                        "seq", 1,
                        "entities", Collections.emptyList(),
                        "claims", Collections.emptyList(),
                        "trace", Map.of("promptVersion", "v1.0") // extractionMethod and parsed are omitted
                ))
        );

        PipelineOrchestrationService service = createServiceWithMockExtraction();
        Run run = service.executePipeline("proj-101", "MANUAL", List.of("doc-101"));

        assertEquals("COMPLETED", run.getStatus());
        assertEquals(1, savedTraces.size());
        ExtractionTrace trace = savedTraces.get(0);
        assertEquals("UNKNOWN", trace.getExtractionMethod());
        assertFalse(trace.isParsed());
        assertNull(trace.getRawOutput());
    }

    @Test
    void testExtractionTraceProvenance_embeddedFallbackDirect() {
        PipelineOrchestrationService service = createServiceWithMockExtraction();
        Map<String, Object> fallback = service.runEmbeddedFallback("report.txt", "Fallback bytes".getBytes(StandardCharsets.UTF_8));

        assertNotNull(fallback);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> extractions = (List<Map<String, Object>>) fallback.get("extractions");
        assertNotNull(extractions);
        assertFalse(extractions.isEmpty());

        @SuppressWarnings("unchecked")
        Map<String, Object> trace = (Map<String, Object>) extractions.get(0).get("trace");
        assertNotNull(trace);
        assertEquals("EMBEDDED_FALLBACK", trace.get("extractionMethod"));
        assertEquals(false, trace.get("parsed"));
    }

    @Test
    void pdfExtractionFailureDoesNotCreateFilenamePlaceholder() {
        mockExtractionResult = null;
        PipelineOrchestrationService service = createServiceWithMockExtraction();
        ReflectionTestUtils.setField(service, "extractionServiceUrl", "http://127.0.0.1:1");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> service.callExtractionService("scanned.pdf", new byte[]{0x25, 0x50, 0x44, 0x46}, "application/pdf"));

        assertTrue(error.getMessage().contains("No filename placeholder was added to the graph"));
        assertTrue(savedEntities.isEmpty());
    }

    @Test
    void testFailureHandling_partialPersistenceRestoresProjectStatusAndSetsRunFailed() {
        mockExtractionResult = Map.of(
                "chunks", List.of(Map.of("seq", 1, "text", "Some text")),
                "extractions", List.of(Map.of(
                        "seq", 1,
                        "entities", List.of(Map.of("name", "Acme", "type", "ORGANIZATION")),
                        "claims", List.of(Map.of(
                                "subject", "Acme",
                                "predicate", "LAUNCHED",
                                "object", "Titan"
                        ))
                ))
        );
        // Force claim persistence to throw exception
        simulateFailureOnClaimSave = true;

        PipelineOrchestrationService service = createServiceWithMockExtraction();
        Run run = service.executePipeline("proj-101", "MANUAL", List.of("doc-101"));

        assertNotNull(run);
        assertEquals("FAILED", run.getStatus());
        assertTrue(run.getError().contains("Simulated database failure"));

        // Verify project status was restored to original status "DRAFT"
        Project proj = projects.get("proj-101");
        assertNotNull(proj);
        assertEquals("DRAFT", proj.getStatus());
    }

    @Test
    void testHistoricalRelationshipPreservation_andIsolation() {
        // 1. Existing claim & relationship from a prior run
        Claim priorClaim = Claim.builder()
                .id("claim-prior")
                .projectId("proj-101")
                .documentId("doc-101")
                .subjectId("ent-1")
                .predicate("ACQUIRED")
                .objectId("ent-2")
                .confidence(0.95)
                .runId("run-historical-1")
                .build();
        savedClaims.add(priorClaim);

        Relationship priorRel = Relationship.builder()
                .id("rel-prior")
                .projectId("proj-101")
                .runId("run-historical-1")
                .from(new Relationship.NodeReference("ENTITY", "ent-1"))
                .to(new Relationship.NodeReference("ENTITY", "ent-2"))
                .type("ACQUIRED")
                .directed(true)
                .confidence(0.95)
                .supportingClaimIds(List.of("claim-prior"))
                .documentIds(List.of("doc-101"))
                .build();
        savedRelationships.add(priorRel);

        // 2. Existing legacy claim & relationship with null runId
        Claim legacyClaim = Claim.builder()
                .id("claim-legacy")
                .projectId("proj-101")
                .documentId("doc-101")
                .subjectId("ent-3")
                .predicate("PARTNERED_WITH")
                .objectId("ent-4")
                .confidence(0.85)
                .runId(null)
                .build();
        savedClaims.add(legacyClaim);

        Relationship legacyRel = Relationship.builder()
                .id("rel-legacy")
                .projectId("proj-101")
                .runId(null)
                .from(new Relationship.NodeReference("ENTITY", "ent-3"))
                .to(new Relationship.NodeReference("ENTITY", "ent-4"))
                .type("PARTNERED_WITH")
                .directed(true)
                .confidence(0.85)
                .supportingClaimIds(List.of("claim-legacy"))
                .documentIds(List.of("doc-101"))
                .build();
        savedRelationships.add(legacyRel);

        // 3. Current run extracts 1 new claim
        mockExtractionResult = Map.of(
                "chunks", List.of(Map.of("seq", 1, "text", "Current Text")),
                "extractions", List.of(Map.of(
                        "seq", 1,
                        "entities", List.of(
                                Map.of("name", "ent-5", "type", "ORGANIZATION"),
                                Map.of("name", "ent-6", "type", "PRODUCT")
                        ),
                        "claims", List.of(Map.of(
                                "subject", "ent-5",
                                "predicate", "LAUNCHED",
                                "object", "ent-6",
                                "exact_span", "ent-5 launched ent-6"
                        ))
                ))
        );

        PipelineOrchestrationService service = createServiceWithMockExtraction();
        Run currentRun = service.executePipeline("proj-101", "MANUAL", List.of("doc-101"));

        assertEquals("COMPLETED", currentRun.getStatus());

        // Prior run and legacy relationships must be preserved
        assertTrue(savedRelationships.stream().anyMatch(r -> "rel-prior".equals(r.getId()) && "run-historical-1".equals(r.getRunId())));
        assertTrue(savedRelationships.stream().anyMatch(r -> "rel-legacy".equals(r.getId()) && r.getRunId() == null));

        // Exactly one new relationship should be created for the current run
        List<Relationship> currentRunRels = savedRelationships.stream()
                .filter(r -> Objects.equals(r.getRunId(), currentRun.getId()))
                .toList();
        assertEquals(1, currentRunRels.size(), "Only current-run claim should generate a relationship for current run");
        Relationship newRel = currentRunRels.get(0);
        assertEquals("LAUNCHED", newRel.getType());
        assertNotNull(newRel.getFrom().getId());
        assertNotNull(newRel.getTo().getId());

        // Previous-run claims must not generate new relationships
        long countPriorPredRels = savedRelationships.stream().filter(r -> "ACQUIRED".equals(r.getType())).count();
        assertEquals(1, countPriorPredRels, "No duplicate relationships generated for prior claims");

        // Legacy claim with null runId was not assigned to the current run
        assertNull(legacyClaim.getRunId());
        long countLegacyPredRels = savedRelationships.stream().filter(r -> "PARTNERED_WITH".equals(r.getType())).count();
        assertEquals(1, countLegacyPredRels, "No duplicate relationships generated for legacy claims");

        // Total relationships = 3 (1 prior + 1 legacy + 1 current run)
        assertEquals(3, savedRelationships.size());

        // Project statistics and conflict detection still use allClaims (3 claims total)
        Project updatedProj = projects.get("proj-101");
        assertNotNull(updatedProj);
        assertEquals(3, updatedProj.getStats().getClaims(), "Project stats claims count must use allClaims");
    }

    @Test
    void testRealWorldAliasResolutionAndTemporalNormalization() {
        mockExtractionResult = Map.of(
                "pageCount", 4,
                "meta", Map.of("producer", "Adobe PDF"),
                "chunks", List.of(Map.of(
                        "seq", 1,
                        "text", "Chief Executive John Smith confirmed Acme Corp acquired Nexus Tech on January 15, 2024.",
                        "kind", "PARAGRAPH",
                        "location", Map.of("page", 2, "paragraph", 3, "subPart", "1")
                )),
                "extractions", List.of(Map.of(
                        "seq", 1,
                        "entities", List.of(
                                Map.of("name", "John Smith", "type", "PERSON", "aliases", List.of("J. Smith")),
                                Map.of("name", "Acme Corporation", "type", "ORGANIZATION", "aliases", List.of("Acme Corp")),
                                Map.of("name", "Nexus Tech", "type", "ORGANIZATION", "aliases", List.of())
                        ),
                        "claims", List.of(
                                Map.of(
                                        "subject", "Acme Corp",
                                        "predicate", "ACQUIRED",
                                        "object", "Nexus Tech",
                                        "date", "January 15, 2024",
                                        "exact_span", "Acme Corp acquired Nexus Tech on January 15, 2024",
                                        "confidence", 0.94
                                ),
                                Map.of(
                                        "subject", "Dr. John Smith",
                                        "predicate", "CEO_OF",
                                        "object", "Acme Corporation",
                                        "exact_span", "Chief Executive John Smith confirmed Acme Corp",
                                        "confidence", 0.88
                                )
                        ),
                        "events", List.of(),
                        "citations", List.of(),
                        "trace", Map.of("extractionMethod", "OLLAMA", "parsed", true)
                ))
        );

        PipelineOrchestrationService service = createServiceWithMockExtraction();
        Run run = service.executePipeline("proj-101", "INITIAL", List.of("doc-101"));

        assertEquals("COMPLETED", run.getStatus());
        assertEquals(2, savedClaims.size());

        Claim acqClaim = savedClaims.get(0);
        assertNotNull(acqClaim.getSubjectId(), "Alias 'Acme Corp' must resolve to 'Acme Corporation'");
        assertNotNull(acqClaim.getObjectId(), "Object 'Nexus Tech' must resolve");
        assertNotNull(acqClaim.getTime());
        assertEquals("2024-01-15", acqClaim.getTime().getStart(), "Date must normalize to ISO YYYY-MM-DD");

        Claim ceoClaim = savedClaims.get(1);
        assertNotNull(ceoClaim.getSubjectId(), "Title-prefixed 'Dr. John Smith' must resolve to 'John Smith'");
        assertNotNull(ceoClaim.getObjectId());

        assertEquals(2, savedRelationships.size(), "Both alias-resolved claims must emit graph relationships");
        DocumentMetadata updatedDoc = documents.get("doc-101");
        assertEquals(4, updatedDoc.getPageCount());
        assertEquals(1, updatedDoc.getStats().getChunkCount());
    }
}
