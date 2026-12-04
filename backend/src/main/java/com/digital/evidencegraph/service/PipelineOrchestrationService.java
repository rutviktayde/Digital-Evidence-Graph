package com.digital.evidencegraph.service;

import com.digital.evidencegraph.dbms.service.SqlMirrorService;
import com.digital.evidencegraph.dsa.ds.Trie;
import com.digital.evidencegraph.dsa.ds.UnionFind;
import com.digital.evidencegraph.model.*;
import com.digital.evidencegraph.oop.rules.ConflictDetector;
import com.digital.evidencegraph.repository.Repositories.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.gridfs.GridFsResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class PipelineOrchestrationService {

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
    private final ExtractionTraceRepository traceRepo;
    private final EvidenceFragmentRepository evidenceFragmentRepo;
    private final EvidenceFragmentService evidenceFragmentService;

    private final GridFsStorageService gridFsStorageService;
    private final ConflictDetector conflictDetector;
    private final SqlMirrorService sqlMirrorService;
    private final AuthService authService;

    @Value("${extraction.service.url:http://localhost:8000}")
    private String extractionServiceUrl;

    @Value("${extraction.service.timeout-ms:600000}")
    private int extractionTimeoutMs = 600_000;

    private static final Pattern TITLE_PREFIX_PATTERN = Pattern.compile(
            "^(?:Dr|Mr|Mrs|Ms|Prof|Chief\\s+Executive(?:\\s+Officer)?|Chief\\s+Operating\\s+Officer|" +
            "Chief\\s+Financial\\s+Officer|CEO|CFO|COO|CTO|President|Vice\\s+President|Director|Chairman|Senator|Judge)\\.?\\s+",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern CORP_SUFFIX_PATTERN = Pattern.compile(
            "[,\\s]+(?:Incorporated|Inc\\.?|Corporation|Corp\\.?|Limited|Ltd\\.?|LLC|LLP|PLC|GmbH|Co\\.)$",
            Pattern.CASE_INSENSITIVE);

    private static final Map<String, String> MONTH_MAP = Map.ofEntries(
            Map.entry("january", "01"), Map.entry("jan", "01"),
            Map.entry("february", "02"), Map.entry("feb", "02"),
            Map.entry("march", "03"), Map.entry("mar", "03"),
            Map.entry("april", "04"), Map.entry("apr", "04"),
            Map.entry("may", "05"),
            Map.entry("june", "06"), Map.entry("jun", "06"),
            Map.entry("july", "07"), Map.entry("jul", "07"),
            Map.entry("august", "08"), Map.entry("aug", "08"),
            Map.entry("september", "09"), Map.entry("sep", "09"), Map.entry("sept", "09"),
            Map.entry("october", "10"), Map.entry("oct", "10"),
            Map.entry("november", "11"), Map.entry("nov", "11"),
            Map.entry("december", "12"), Map.entry("dec", "12")
    );

    private static final Pattern ISO_DATE_PATTERN = Pattern.compile("\\b(\\d{4}-\\d{2}-\\d{2})\\b");
    private static final Pattern MONTH_DAY_YEAR_PATTERN = Pattern.compile(
            "\\b(January|February|March|April|May|June|July|August|September|October|November|December|" +
            "Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?(?:,\\s*|\\s+)(\\d{4})\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DAY_MONTH_YEAR_PATTERN = Pattern.compile(
            "\\b(\\d{1,2})\\s+(January|February|March|April|May|June|July|August|September|October|November|December|" +
            "Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)\\.?\\s+(\\d{4})\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MONTH_YEAR_PATTERN = Pattern.compile(
            "\\b(January|February|March|April|May|June|July|August|September|October|November|December)\\s+(\\d{4})\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SLASH_DATE_PATTERN = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})/(\\d{4})\\b");
    private static final Pattern YEAR_ONLY_PATTERN = Pattern.compile("\\b(19\\d{2}|20\\d{2})\\b");

    /**
     * Executes the end-to-end evidence graph pipeline.
     * Supports both initial project ingestion and incremental "Research More!" passes.
     */
    public Run executePipeline(String projectId, String trigger, List<String> documentIds) {
        log.info("Starting pipeline execution for project {}. Trigger: {}", projectId, trigger);

        Project project = projectRepo.findById(projectId)
                .orElseThrow(() -> new IllegalArgumentException("Project not found: " + projectId));

        String originalStatus = project.getStatus();
        project.setStatus("PROCESSING");
        projectRepo.save(project);

        Run run = Run.builder()
                .projectId(projectId)
                .userId(project.getUserId())
                .trigger(trigger != null ? trigger : "INITIAL")
                .documentIds(documentIds != null ? documentIds : new ArrayList<>())
                .status("RUNNING")
                .startedAt(Instant.now())
                .build();
        Run savedRun = runRepo.save(run);

        try {
            List<DocumentMetadata> allProjectDocs = docRepo.findByProjectIdAndDeletedAtIsNull(projectId);
            if (allProjectDocs == null) allProjectDocs = new ArrayList<>();

            List<DocumentMetadata> docsToProcess;
            if (documentIds != null && !documentIds.isEmpty()) {
                docsToProcess = docRepo.findAllById(documentIds);
            } else {
                docsToProcess = allProjectDocs;
            }

            // Build Trie and UnionFind for entity resolution
            List<Entity> existingEntities = entityRepo.findByProjectId(projectId);
            if (existingEntities == null) existingEntities = new ArrayList<>();
            Trie aliasTrie = new Trie();
            UnionFind<String> dsu = new UnionFind<>();
            Map<String, Entity> entityMap = new HashMap<>();
            Map<String, Set<String>> entityDocIds = new HashMap<>();

            for (Entity e : existingEntities) {
                if (e.getId() == null) continue;
                aliasTrie.insert(e.getCanonicalName(), e.getId(), e.getCanonicalName());
                entityMap.put(e.getId(), e);
                dsu.add(e.getId());
                entityDocIds.put(e.getId(), new HashSet<>());
                if (e.getAliases() != null) {
                    for (String alias : e.getAliases()) {
                        aliasTrie.insert(alias, e.getId(), e.getCanonicalName());
                    }
                }
            }

            List<Mention> existingMentions = mentionRepo.findByProjectId(projectId);
            if (existingMentions != null) {
                for (Mention m : existingMentions) {
                    if (m.getEntityId() != null && m.getDocumentId() != null) {
                        entityDocIds.computeIfAbsent(m.getEntityId(), k -> new HashSet<>()).add(m.getDocumentId());
                    }
                }
            }

            int chunksCount = 0;
            int newEntitiesCount = 0;
            int claimsCount = 0;
            Set<Entity> modifiedEntities = new LinkedHashSet<>();

            for (DocumentMetadata doc : docsToProcess) {
                if (doc.getDeletedAt() != null) {
                    continue;
                }
                if ("ANALYZED".equals(doc.getStatus()) && !"RESEARCH_MORE".equals(trigger)
                        && (documentIds == null || !documentIds.contains(doc.getId()))) {
                    continue;
                }

                // Clean up previous AI-extracted artifacts for this document so re-runs do not duplicate data
                if ("ANALYZED".equals(doc.getStatus()) || "FAILED".equals(doc.getStatus()) || "EXTRACTING".equals(doc.getStatus())) {
                    chunkRepo.deleteByDocumentId(doc.getId());
                    mentionRepo.deleteByDocumentId(doc.getId());
                    claimRepo.deleteByDocumentIdAndLockedFalse(doc.getId());
                    evidenceRepo.deleteByDocumentId(doc.getId());
                    evidenceFragmentRepo.deleteByDocumentId(doc.getId());
                }

                doc.setStatus("EXTRACTING");
                doc.setError(null);
                docRepo.save(doc);

                // 1. Fetch file from GridFS
                String gridfsId = doc.getFile() != null ? doc.getFile().getGridfsId() : null;
                GridFsResource fileResource = gridfsId != null ? gridFsStorageService.getFile(gridfsId) : null;
                if (fileResource == null) {
                    doc.setStatus("FAILED");
                    doc.setError("File not found in GridFS");
                    docRepo.save(doc);
                    continue;
                }

                byte[] fileBytes;
                try (InputStream is = fileResource.getInputStream()) {
                    fileBytes = is.readAllBytes();
                }

                // 2. Call Python extraction microservice
                Map<String, Object> extractionResult = callExtractionService(doc.getOriginalName(), fileBytes, doc.getMime());

                if (extractionResult == null || !extractionResult.containsKey("chunks")) {
                    doc.setStatus("FAILED");
                    doc.setError("Extraction service failed to process document");
                    docRepo.save(doc);
                    continue;
                }

                if (extractionResult.get("pageCount") instanceof Number pc) {
                    doc.setPageCount(Math.max(1, pc.intValue()));
                }
                if (extractionResult.get("meta") instanceof Map<?, ?> metaMap) {
                    Map<String, Object> cleanMeta = new HashMap<>();
                    metaMap.forEach((k, v) -> {
                        if (k != null) cleanMeta.put(String.valueOf(k), v);
                    });
                    doc.setMeta(cleanMeta);
                }

                // 3. Persist Chunks
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> rawChunks = (List<Map<String, Object>>) extractionResult.get("chunks");
                Map<Integer, String> seqToChunkId = new HashMap<>();
                Map<Integer, Chunk> seqToChunkObj = new HashMap<>();
                int docChunkCount = 0;

                for (Map<String, Object> rc : rawChunks) {
                    Chunk chunk = convertRawChunk(rc, projectId, doc.getId());
                    if (chunk == null) {
                        continue;
                    }
                    Chunk savedChunk = chunkRepo.save(chunk);
                    seqToChunkId.put(chunk.getSeq(), savedChunk.getId());
                    seqToChunkObj.put(chunk.getSeq(), savedChunk);
                    chunksCount++;
                    docChunkCount++;
                }

                // 4. Process Extractions (Entities, Claims, Mentions, Events, Citations)
                Set<String> docEntityIds = new HashSet<>();
                int docClaimsCount = 0;
                Set<String> extractedCitations = new LinkedHashSet<>();

                @SuppressWarnings("unchecked")
                List<Map<String, Object>> extractions = (List<Map<String, Object>>) extractionResult.get("extractions");
                if (extractions != null) {
                    for (Map<String, Object> ext : extractions) {
                        int chunkSeq = ext.get("seq") instanceof Number ? ((Number) ext.get("seq")).intValue() : -1;
                        String chunkId = seqToChunkId.get(chunkSeq);
                        if (chunkId == null) {
                            continue;
                        }
                        Chunk chunkObj = seqToChunkObj.get(chunkSeq);

                        // Entities
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> rawEntities = (List<Map<String, Object>>) ext.get("entities");
                        if (rawEntities != null) {
                            for (Map<String, Object> re : rawEntities) {
                                String name = re.get("name") instanceof String s ? s.trim() : null;
                                String type = re.get("type") instanceof String t && !t.isBlank() ? t : "OTHER";
                                if (name == null || name.isBlank()) continue;

                                List<String> extractedAliases = extractStringList(re.get("aliases"));

                                Optional<String> matchedId = resolveEntityId(name, extractedAliases, aliasTrie, entityMap);
                                Entity entity;

                                if (matchedId.isPresent() && entityMap.containsKey(matchedId.get())) {
                                    entity = entityMap.get(matchedId.get());
                                    if (entity.getMetrics() == null) {
                                        entity.setMetrics(new Entity.EntityMetrics());
                                    }
                                    entity.getMetrics().setMentionCount(entity.getMetrics().getMentionCount() + 1);
                                    entity.getMetrics().setUpdatedAt(Instant.now());
                                    if (!entity.isLocked()) {
                                        if ("OTHER".equals(entity.getType()) && !"OTHER".equals(type)) {
                                            entity.setType(type);
                                        }
                                        mergeAliases(entity, name, extractedAliases, aliasTrie);
                                    }
                                    entity.setUpdatedAt(Instant.now());
                                    entity = entityRepo.save(entity);
                                    entityMap.put(entity.getId(), entity);
                                    modifiedEntities.add(entity);
                                } else {
                                    List<String> initialAliases = new ArrayList<>();
                                    for (String al : extractedAliases) {
                                        if (!al.equalsIgnoreCase(name) && initialAliases.stream().noneMatch(a -> a.equalsIgnoreCase(al))) {
                                            initialAliases.add(al);
                                        }
                                    }
                                    entity = Entity.builder()
                                            .projectId(projectId)
                                            .canonicalName(name)
                                            .type(type)
                                            .aliases(initialAliases)
                                            .origin("AI")
                                            .locked(false)
                                            .metrics(Entity.EntityMetrics.builder()
                                                    .mentionCount(1)
                                                    .documentCount(1)
                                                    .avgConfidence(0.9)
                                                    .aggregatedConfidence(0.9)
                                                    .degree(1)
                                                    .updatedAt(Instant.now())
                                                    .build())
                                            .createdAt(Instant.now())
                                            .updatedAt(Instant.now())
                                            .build();

                                    entity = entityRepo.save(entity);
                                    entityMap.put(entity.getId(), entity);
                                    aliasTrie.insert(name, entity.getId(), entity.getCanonicalName());
                                    for (String al : initialAliases) {
                                        aliasTrie.insert(al, entity.getId(), entity.getCanonicalName());
                                    }
                                    dsu.add(entity.getId());
                                    newEntitiesCount++;
                                    modifiedEntities.add(entity);
                                }

                                docEntityIds.add(entity.getId());
                                entityDocIds.computeIfAbsent(entity.getId(), k -> new HashSet<>()).add(doc.getId());

                                // Save Mention
                                Mention mention = Mention.builder()
                                        .projectId(projectId)
                                        .documentId(doc.getId())
                                        .chunkId(chunkId)
                                        .entityId(entity.getId())
                                        .surfaceText(name)
                                        .confidence(0.95)
                                        .runId(savedRun.getId())
                                        .origin("AI")
                                        .build();
                                mentionRepo.save(mention);
                            }
                        }

                        // Events map for temporal enrichment
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> rawEvents = (List<Map<String, Object>>) ext.get("events");

                        // Claims
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> rawClaims = (List<Map<String, Object>>) ext.get("claims");
                        if (rawClaims != null) {
                            for (Map<String, Object> rc : rawClaims) {
                                String subj = rc.get("subject") instanceof String s ? s.trim() : null;
                                String pred = rc.get("predicate") instanceof String p ? p.trim() : null;
                                String obj = rc.get("object") instanceof String o ? o.trim() : null;
                                String exactSpan = rc.get("exact_span") instanceof String es ? es : null;

                                if (subj == null || subj.isBlank() || pred == null || pred.isBlank()) continue;

                                Optional<String> subjId = resolveEntityId(subj, Collections.emptyList(), aliasTrie, entityMap);
                                Optional<String> objId = (obj != null && !obj.isBlank())
                                        ? resolveEntityId(obj, Collections.emptyList(), aliasTrie, entityMap)
                                        : Optional.empty();

                                double claimConfidence = rc.get("confidence") instanceof Number cn
                                        ? Math.max(0.05, Math.min(1.0, cn.doubleValue()))
                                        : 0.9;

                                String claimText = (exactSpan != null && !exactSpan.isBlank())
                                        ? exactSpan
                                        : subj + " " + pred + (obj != null ? " " + obj : "");

                                Map<String, Object> objectValue = null;
                                if (obj != null && !obj.isBlank() && objId.isEmpty()) {
                                    objectValue = Map.of("raw", obj);
                                }

                                String rawDate = rc.get("date") instanceof String d && !d.isBlank() ? d.trim() : null;
                                if (rawDate == null && rc.get("time") instanceof String t && !t.isBlank()) {
                                    rawDate = t.trim();
                                }
                                if (rawDate == null) {
                                    rawDate = findMatchingEventDate(rawEvents, subj, obj);
                                }
                                if (rawDate == null) {
                                    rawDate = extractFirstDateString(claimText);
                                }
                                Claim.ClaimTime claimTime = buildClaimTime(rawDate);

                                Claim claim = Claim.builder()
                                        .projectId(projectId)
                                        .documentId(doc.getId())
                                        .chunkId(chunkId)
                                        .text(claimText)
                                        .subjectId(subjId.filter(entityMap::containsKey).orElse(null))
                                        .predicate(pred)
                                        .objectId(objId.filter(entityMap::containsKey).orElse(null))
                                        .objectValue(objectValue)
                                        .time(claimTime)
                                        .polarity((String) rc.getOrDefault("polarity", "POSITIVE"))
                                        .confidence(claimConfidence)
                                        .runId(savedRun.getId())
                                        .origin("AI")
                                        .build();

                                Integer charStart = null;
                                Integer charEnd = null;

                                @SuppressWarnings("unchecked")
                                Map<String, Object> span = (Map<String, Object>) rc.get("span");

                                if (span != null && exactSpan != null && !exactSpan.isBlank()) {
                                    Object startObj = span.get("start");
                                    Object endObj = span.get("end");

                                    if (startObj instanceof Number && endObj instanceof Number) {
                                        int start = ((Number) startObj).intValue();
                                        int end = ((Number) endObj).intValue();

                                        String rawChunkText = null;
                                        for (Map<String, Object> rawChunk : rawChunks) {
                                            if (rawChunk.get("seq") instanceof Number
                                                    && ((Number) rawChunk.get("seq")).intValue() == chunkSeq) {
                                                rawChunkText = (String) rawChunk.get("text");
                                                break;
                                            }
                                        }

                                        if (rawChunkText != null
                                                && start >= 0
                                                && end > start
                                                && end <= rawChunkText.length()) {
                                            String extracted = rawChunkText.substring(start, end);
                                            if (exactSpan.equals(extracted)) {
                                                charStart = start;
                                                charEnd = end;
                                            }
                                        }
                                    }
                                }

                                EvidenceFragment fragment = null;
                                String fragmentId = null;

                                if (charStart != null && charEnd != null) {
                                    String locInfo = formatLocationInfo(chunkObj);
                                    fragment = evidenceFragmentService.createOrGetFragment(
                                            projectId,
                                            savedRun.getId(),
                                            doc.getId(),
                                            chunkId,
                                            charStart,
                                            charEnd,
                                            exactSpan,
                                            locInfo,
                                            doc.getSha256() != null ? doc.getSha256() : ""
                                    );

                                    if (fragment != null) {
                                        fragmentId = fragment.getId();
                                    }
                                }

                                if (fragmentId != null) {
                                    claim.setSpan(Mention.TextSpan.builder().start(charStart).end(charEnd).build());
                                    claim.setEvidenceStatus("VERIFIED");
                                    claim.getEvidenceFragmentIds().add(fragmentId);
                                }
                                Claim savedClaim = claimRepo.save(claim);
                                claimsCount++;
                                docClaimsCount++;
                                sqlMirrorService.syncClaim(savedClaim);

                                if (fragmentId != null) {
                                    Evidence ev = Evidence.builder()
                                            .projectId(projectId)
                                            .claimId(savedClaim.getId())
                                            .documentId(doc.getId())
                                            .chunkId(chunkId)
                                            .kind("SUPPORTS")
                                            .score(claimConfidence)
                                            .excerpt(exactSpan)
                                            .runId(savedRun.getId())
                                            .evidenceFragmentId(fragmentId)
                                            .build();
                                    evidenceRepo.save(ev);
                                }
                            }
                        }

                        // Citations
                        extractedCitations.addAll(extractStringList(ext.get("citations")));

                        // Trace
                        @SuppressWarnings("unchecked")
                        Map<String, Object> rawTrace = (Map<String, Object>) ext.get("trace");
                        if (rawTrace != null) {
                            String extMethod = rawTrace.get("extractionMethod") instanceof String em && !em.isBlank() ? em : "UNKNOWN";
                            boolean parsed = Boolean.TRUE.equals(rawTrace.get("parsed"));
                            ExtractionTrace trace = ExtractionTrace.builder()
                                    .runId(savedRun.getId())
                                    .documentId(doc.getId())
                                    .chunkId(chunkId)
                                    .extractionMethod(extMethod)
                                    .promptVersion((String) rawTrace.getOrDefault("promptVersion", "v1.0"))
                                    .rawOutput((String) rawTrace.get("rawOutput"))
                                    .parsed(parsed)
                                    .parseError((String) rawTrace.get("parseError"))
                                    .latencyMs(rawTrace.get("latencyMs") instanceof Number n ? n.longValue() : 0L)
                                    .createdAt(Instant.now())
                                    .build();
                            traceRepo.save(trace);
                        }
                    }
                }

                // Resolve citations to other project documents
                if (!extractedCitations.isEmpty()) {
                    List<String> resolvedCites = resolveDocumentCitations(doc, extractedCitations, allProjectDocs);
                    if (!resolvedCites.isEmpty()) {
                        doc.setCites(resolvedCites);
                    }
                }

                doc.setStats(DocumentMetadata.DocumentStats.builder()
                        .chunkCount(docChunkCount)
                        .entityCount(docEntityIds.size())
                        .claimCount(docClaimsCount)
                        .build());
                doc.setStatus("ANALYZED");
                doc.setUpdatedAt(Instant.now());
                docRepo.save(doc);
                sqlMirrorService.syncDocument(doc);
            }

            // 5. Run Polymorphic Conflict Detection (replace OPEN conflicts, preserve manually reviewed ones)
            List<Claim> allClaims = claimRepo.findByProjectId(projectId);
            if (allClaims == null) allClaims = new ArrayList<>();
            conflictRepo.deleteByProjectIdAndStatus(projectId, "OPEN");

            List<Conflict> existingNonOpen = conflictRepo.findByProjectId(projectId);
            Set<String> existingKeys = new HashSet<>();
            if (existingNonOpen != null) {
                for (Conflict ec : existingNonOpen) {
                    existingKeys.add(conflictSignature(ec));
                }
            }

            List<Conflict> detectedConflicts = conflictDetector.detectConflicts(allClaims, Collections.emptyMap());
            List<Conflict> savedNewConflicts = new ArrayList<>();
            for (Conflict cf : detectedConflicts) {
                String sig = conflictSignature(cf);
                if (existingKeys.add(sig)) {
                    cf.setRunId(savedRun.getId());
                    Conflict savedCf = conflictRepo.save(cf);
                    savedNewConflicts.add(savedCf);
                    sqlMirrorService.syncConflict(savedCf);
                }
            }

            // 6. Build & Persist Graph Relationships
            relRepo.deleteByProjectIdAndRunId(projectId, savedRun.getId());
            List<Claim> currentRunClaims = allClaims.stream()
                    .filter(c -> Objects.equals(c.getRunId(), savedRun.getId()))
                    .toList();
            for (Claim c : currentRunClaims) {
                if (c.getSubjectId() != null && c.getObjectId() != null
                        && entityMap.containsKey(c.getSubjectId())
                        && entityMap.containsKey(c.getObjectId())) {
                    Relationship rel = Relationship.builder()
                            .projectId(projectId)
                            .from(new Relationship.NodeReference("ENTITY", c.getSubjectId()))
                            .to(new Relationship.NodeReference("ENTITY", c.getObjectId()))
                            .type(c.getPredicate())
                            .directed(true)
                            .confidence(c.getConfidence())
                            .weight(Math.max(0.05, 1.0 - c.getConfidence()))
                            .supportingClaimIds(List.of(c.getId()))
                            .evidenceFragmentIds(c.getEvidenceFragmentIds() != null ? c.getEvidenceFragmentIds() : List.of())
                            .evidenceStatus("VERIFIED".equals(c.getEvidenceStatus()) ? "VERIFIED" : "UNVERIFIED")
                            .documentIds(c.getDocumentId() != null ? List.of(c.getDocumentId()) : List.of())
                            .derivation("EXTRACTED")
                            .runId(savedRun.getId())
                            .build();
                    relRepo.save(rel);
                    sqlMirrorService.syncRelationship(rel);
                }
            }

            // Update entity documentCount and degree from all project relationships & sync SQL mirror
            List<Relationship> allRels = relRepo.findByProjectId(projectId);
            Map<String, Integer> degreeMap = new HashMap<>();
            if (allRels != null) {
                for (Relationship r : allRels) {
                    if (r.getFrom() != null && r.getFrom().getId() != null) {
                        degreeMap.merge(r.getFrom().getId(), 1, Integer::sum);
                    }
                    if (r.getTo() != null && r.getTo().getId() != null) {
                        degreeMap.merge(r.getTo().getId(), 1, Integer::sum);
                    }
                }
            }
            for (Entity entity : modifiedEntities) {
                if (entity.getMetrics() == null) entity.setMetrics(new Entity.EntityMetrics());
                int docCnt = entityDocIds.getOrDefault(entity.getId(), Collections.emptySet()).size();
                if (docCnt > 0) entity.getMetrics().setDocumentCount(docCnt);
                int deg = degreeMap.getOrDefault(entity.getId(), 0);
                entity.getMetrics().setDegree(Math.max(1, deg));
                entityRepo.save(entity);
                sqlMirrorService.syncEntity(entity);
            }

            // 7. Update Project Status & Stats
            List<Conflict> allConflictsAfter = conflictRepo.findByProjectId(projectId);
            int totalConflictsCount = allConflictsAfter != null && !allConflictsAfter.isEmpty()
                    ? allConflictsAfter.size()
                    : savedNewConflicts.size();

            List<DocumentMetadata> activeDocs = docRepo.findByProjectIdAndDeletedAtIsNull(projectId);
            List<Entity> activeEntities = entityRepo.findByProjectId(projectId);

            project.setStatus("ACTIVE");
            project.setGraphVersion(project.getGraphVersion() + 1);
            project.setDirty(false);
            project.setStats(Project.ProjectStats.builder()
                    .documents(activeDocs != null ? activeDocs.size() : 0)
                    .entities(activeEntities != null ? activeEntities.size() : 0)
                    .claims(allClaims.size())
                    .conflicts(totalConflictsCount)
                    .build());
            project.setUpdatedAt(Instant.now());
            projectRepo.save(project);
            sqlMirrorService.syncProject(project);

            authService.syncUserProjectDataEntities(
                    project.getUserId(),
                    project.getId(),
                    project.getName(),
                    project.getDescription(),
                    project.getGraphVersion()
            );

            savedRun.setStatus("COMPLETED");
            savedRun.setFinishedAt(Instant.now());
            savedRun.setCounters(Run.RunCounters.builder()
                    .chunks(chunksCount)
                    .entities(newEntitiesCount)
                    .claims(claimsCount)
                    .conflicts(totalConflictsCount)
                    .evidenceFragments(evidenceFragmentRepo.countByRunId(savedRun.getId()))
                    .build());
            return runRepo.save(savedRun);

        } catch (Exception ex) {
            log.error("Pipeline run failed for project {}: {}", projectId, ex.getMessage(), ex);
            savedRun.setStatus("FAILED");
            savedRun.setError(ex.getMessage());
            savedRun.setFinishedAt(Instant.now());
            project.setStatus(originalStatus);
            projectRepo.save(project);
            return runRepo.save(savedRun);
        }
    }

    private Optional<String> resolveEntityId(String surface, List<String> aliases, Trie aliasTrie, Map<String, Entity> entityMap) {
        if (surface == null || surface.isBlank()) return Optional.empty();
        Optional<String> direct = aliasTrie.searchExact(surface);
        if (direct.isPresent() && entityMap.containsKey(direct.get())) return direct;

        for (String candidate : buildNormalizedCandidates(surface)) {
            Optional<String> match = aliasTrie.searchExact(candidate);
            if (match.isPresent() && entityMap.containsKey(match.get())) return match;
        }
        for (String alias : aliases) {
            if (alias == null || alias.isBlank()) continue;
            Optional<String> match = aliasTrie.searchExact(alias);
            if (match.isPresent() && entityMap.containsKey(match.get())) return match;
        }
        return Optional.empty();
    }

    private List<String> buildNormalizedCandidates(String surface) {
        List<String> candidates = new ArrayList<>();
        String noTitle = TITLE_PREFIX_PATTERN.matcher(surface.trim()).replaceFirst("").trim();
        if (!noTitle.equals(surface.trim()) && !noTitle.isBlank()) {
            candidates.add(noTitle);
        }
        String noSuffix = CORP_SUFFIX_PATTERN.matcher(noTitle).replaceFirst("").trim();
        if (!noSuffix.equals(noTitle) && !noSuffix.isBlank()) {
            candidates.add(noSuffix);
        }
        return candidates;
    }

    private void mergeAliases(Entity entity, String observedName, List<String> extractedAliases, Trie aliasTrie) {
        if (entity.getAliases() == null) {
            entity.setAliases(new ArrayList<>());
        }
        List<String> toAdd = new ArrayList<>();
        if (!observedName.equalsIgnoreCase(entity.getCanonicalName())) {
            toAdd.add(observedName);
        }
        toAdd.addAll(extractedAliases);
        for (String candidate : toAdd) {
            if (candidate == null || candidate.isBlank()) continue;
            if (candidate.equalsIgnoreCase(entity.getCanonicalName())) continue;
            boolean already = entity.getAliases().stream().anyMatch(a -> a.equalsIgnoreCase(candidate));
            if (!already) {
                entity.getAliases().add(candidate);
                aliasTrie.insert(candidate, entity.getId(), entity.getCanonicalName());
            }
        }
    }

    private List<String> extractStringList(Object raw) {
        List<String> out = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String s && !s.isBlank()) {
                    out.add(s.trim());
                }
            }
        }
        return out;
    }

    private String findMatchingEventDate(List<Map<String, Object>> events, String subj, String obj) {
        if (events == null || events.isEmpty()) return null;
        for (Map<String, Object> ev : events) {
            Object dateObj = ev.get("date");
            if (!(dateObj instanceof String d) || d.isBlank()) continue;
            List<String> participants = extractStringList(ev.get("participants"));
            boolean matchesSubj = subj != null && participants.stream().anyMatch(p -> p.equalsIgnoreCase(subj));
            boolean matchesObj = obj != null && participants.stream().anyMatch(p -> p.equalsIgnoreCase(obj));
            if (matchesSubj || matchesObj) {
                return d.trim();
            }
        }
        return null;
    }

    private String extractFirstDateString(String text) {
        if (text == null || text.isBlank()) return null;
        Matcher m1 = ISO_DATE_PATTERN.matcher(text);
        if (m1.find()) return m1.group(1);
        Matcher m2 = MONTH_DAY_YEAR_PATTERN.matcher(text);
        if (m2.find()) return m2.group(0);
        Matcher m3 = DAY_MONTH_YEAR_PATTERN.matcher(text);
        if (m3.find()) return m3.group(0);
        Matcher m4 = MONTH_YEAR_PATTERN.matcher(text);
        if (m4.find()) return m4.group(0);
        Matcher m5 = SLASH_DATE_PATTERN.matcher(text);
        if (m5.find()) return m5.group(0);
        return null;
    }

    private Claim.ClaimTime buildClaimTime(String rawDate) {
        if (rawDate == null || rawDate.isBlank()) {
            return new Claim.ClaimTime();
        }
        String trimmed = rawDate.trim();
        Matcher iso = ISO_DATE_PATTERN.matcher(trimmed);
        if (iso.find()) {
            return Claim.ClaimTime.builder().start(iso.group(1)).precision("DAY").raw(trimmed).build();
        }
        Matcher mdy = MONTH_DAY_YEAR_PATTERN.matcher(trimmed);
        if (mdy.find()) {
            String mm = MONTH_MAP.getOrDefault(mdy.group(1).toLowerCase(), "01");
            String dd = String.format("%02d", Integer.parseInt(mdy.group(2)));
            String yyyy = mdy.group(3);
            return Claim.ClaimTime.builder().start(yyyy + "-" + mm + "-" + dd).precision("DAY").raw(trimmed).build();
        }
        Matcher dmy = DAY_MONTH_YEAR_PATTERN.matcher(trimmed);
        if (dmy.find()) {
            String dd = String.format("%02d", Integer.parseInt(dmy.group(1)));
            String mm = MONTH_MAP.getOrDefault(dmy.group(2).toLowerCase(), "01");
            String yyyy = dmy.group(3);
            return Claim.ClaimTime.builder().start(yyyy + "-" + mm + "-" + dd).precision("DAY").raw(trimmed).build();
        }
        Matcher my = MONTH_YEAR_PATTERN.matcher(trimmed);
        if (my.find()) {
            String mm = MONTH_MAP.getOrDefault(my.group(1).toLowerCase(), "01");
            String yyyy = my.group(2);
            return Claim.ClaimTime.builder().start(yyyy + "-" + mm).precision("MONTH").raw(trimmed).build();
        }
        Matcher slash = SLASH_DATE_PATTERN.matcher(trimmed);
        if (slash.find()) {
            String mm = String.format("%02d", Integer.parseInt(slash.group(1)));
            String dd = String.format("%02d", Integer.parseInt(slash.group(2)));
            String yyyy = slash.group(3);
            return Claim.ClaimTime.builder().start(yyyy + "-" + mm + "-" + dd).precision("DAY").raw(trimmed).build();
        }
        Matcher yr = YEAR_ONLY_PATTERN.matcher(trimmed);
        if (yr.find()) {
            return Claim.ClaimTime.builder().start(yr.group(1)).precision("YEAR").raw(trimmed).build();
        }
        return Claim.ClaimTime.builder().start(trimmed).precision("EXACT").raw(trimmed).build();
    }

    private String formatLocationInfo(Chunk chunk) {
        if (chunk == null || chunk.getLocation() == null) return "";
        Chunk.ChunkLocation loc = chunk.getLocation();
        String base = "Page " + loc.getPage() + ", Paragraph " + loc.getParagraph();
        if (loc.getSubPart() != null && !loc.getSubPart().isBlank()) {
            base += " (Part " + loc.getSubPart() + ")";
        }
        return base;
    }

    private List<String> resolveDocumentCitations(DocumentMetadata sourceDoc, Set<String> citations, List<DocumentMetadata> projectDocs) {
        LinkedHashSet<String> citedIds = new LinkedHashSet<>();
        if (sourceDoc.getCites() != null) {
            citedIds.addAll(sourceDoc.getCites());
        }
        for (String cite : citations) {
            String lowCite = cite.toLowerCase();
            for (DocumentMetadata other : projectDocs) {
                if (other.getId() == null || other.getId().equals(sourceDoc.getId())) continue;
                String title = other.getTitle() != null ? other.getTitle().toLowerCase() : "";
                String orig = other.getOriginalName() != null ? other.getOriginalName().toLowerCase() : "";
                String baseTitle = title.replaceFirst("\\.[^.]+$", "");
                if ((!title.isBlank() && lowCite.contains(title))
                        || (!orig.isBlank() && lowCite.contains(orig))
                        || (!baseTitle.isBlank() && baseTitle.length() > 4 && lowCite.contains(baseTitle))) {
                    citedIds.add(other.getId());
                }
            }
        }
        return new ArrayList<>(citedIds);
    }

    private String conflictSignature(Conflict cf) {
        String a = cf.getClaimAId() != null ? cf.getClaimAId() : "";
        String b = cf.getClaimBId() != null ? cf.getClaimBId() : "";
        String first = a.compareTo(b) <= 0 ? a : b;
        String second = a.compareTo(b) <= 0 ? b : a;
        return (cf.getRuleId() != null ? cf.getRuleId() : "") + "::" + first + "::" + second;
    }

    protected Map<String, Object> callExtractionService(String filename, byte[] fileBytes, String mime) {
        try {
            int effectiveReadTimeout = extractionTimeoutMs > 0 ? extractionTimeoutMs : 600_000;
            org.springframework.http.client.SimpleClientHttpRequestFactory requestFactory =
                    new org.springframework.http.client.SimpleClientHttpRequestFactory();
            requestFactory.setConnectTimeout(15_000);
            requestFactory.setReadTimeout(effectiveReadTimeout);
            org.springframework.web.client.RestTemplate restTemplate =
                    new org.springframework.web.client.RestTemplate(requestFactory);

            String base64Content = Base64.getEncoder().encodeToString(fileBytes);
            Map<String, Object> request = new HashMap<>();
            request.put("filename", filename);
            request.put("mime", mime != null ? mime : "application/octet-stream");
            request.put("content_base64", base64Content);

            String targetUrl = extractionServiceUrl + "/api/extract";
            log.info("Calling extraction service at {} for file '{}' (size {} bytes, timeout {} ms)",
                    targetUrl, filename, fileBytes.length, effectiveReadTimeout);

            org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            org.springframework.http.HttpEntity<Map<String, Object>> entity =
                    new org.springframework.http.HttpEntity<>(request, headers);

            @SuppressWarnings("unchecked")
            Map<String, Object> response = restTemplate.postForObject(
                    targetUrl,
                    entity,
                    Map.class);

            if (response != null) {
                log.debug("Extraction service returned keys: {}", response.keySet());
            } else {
                log.debug("Extraction service returned a null response");
            }

            return response;
        } catch (Exception ex) {
            log.warn("Extraction service call FAILED for file '{}'", filename, ex);
            if (isPdfFile(filename, mime)) {
                throw new IllegalStateException(
                        "PDF extraction failed for '" + filename + "'. No filename placeholder was added to the graph. "
                                + "Check the Python extraction service and OCR setup. Cause: " + ex.getMessage(),
                        ex);
            }
            return runEmbeddedFallback(filename, fileBytes);
        }
    }

    private boolean isPdfFile(String filename, String mime) {
        return (filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".pdf"))
                || (mime != null && mime.toLowerCase(Locale.ROOT).contains("pdf"));
    }

    public Chunk convertRawChunk(Map<String, Object> rc, String projectId, String documentId) {
        if (rc == null) {
            return null;
        }
        Object seqObj = rc.get("seq");
        if (!(seqObj instanceof Number)) {
            log.warn("Chunk missing or non-numeric sequence number, skipping chunk for document {}", documentId);
            return null;
        }
        Number seqNum = (Number) seqObj;
        double dVal = seqNum.doubleValue();
        if (dVal <= 0 || Math.floor(dVal) != dVal || Double.isInfinite(dVal) || Double.isNaN(dVal)) {
            log.warn("Chunk sequence number must be a positive integer, skipping chunk for document {}: {}", documentId, seqObj);
            return null;
        }
        int seq = (int) dVal;

        @SuppressWarnings("unchecked")
        Map<String, Object> locMap = rc.get("location") instanceof Map ? (Map<String, Object>) rc.get("location") : Collections.emptyMap();
        int page = 1;
        if (locMap.get("page") instanceof Number) {
            int p = ((Number) locMap.get("page")).intValue();
            if (p > 0) page = p;
        }
        int paragraph = 1;
        if (locMap.get("paragraph") instanceof Number) {
            int pg = ((Number) locMap.get("paragraph")).intValue();
            if (pg > 0) paragraph = pg;
        }
        Object rawSubPart = locMap.containsKey("subPart") ? locMap.get("subPart") : locMap.get("sub_part");
        String subPart = rawSubPart != null ? String.valueOf(rawSubPart) : null;

        List<Integer> bbox = null;
        Object bboxObj = locMap.get("bbox");
        if (bboxObj instanceof List<?> rawBbox && rawBbox.size() == 4) {
            List<Integer> converted = new ArrayList<>();
            boolean allNumbers = true;
            for (Object v : rawBbox) {
                if (v instanceof Number) {
                    converted.add(((Number) v).intValue());
                } else {
                    allNumbers = false;
                    break;
                }
            }
            if (allNumbers) {
                bbox = converted;
            }
        }
        Chunk.ChunkLocation location = Chunk.ChunkLocation.builder()
                .page(page)
                .paragraph(paragraph)
                .subPart(subPart)
                .bbox(bbox)
                .build();

        int charCount = 0;
        Object ccObj = rc.get("charCount");
        if (ccObj instanceof Number) {
            charCount = ((Number) ccObj).intValue();
        }

        return Chunk.builder()
                .projectId(projectId)
                .documentId(documentId)
                .seq(seq)
                .kind(rc.getOrDefault("kind", "PARAGRAPH") instanceof String ? (String) rc.getOrDefault("kind", "PARAGRAPH") : "PARAGRAPH")
                .text(rc.get("text") instanceof String ? (String) rc.get("text") : "")
                .charCount(charCount)
                .location(location)
                .build();
    }

    public Map<String, Object> runEmbeddedFallback(String filename, byte[] fileBytes) {
        String text = new String(fileBytes);
        Map<String, Object> chunk = Map.of(
                "seq", 1,
                "kind", "PARAGRAPH",
                "text", text.length() > 500 ? text.substring(0, 500) : text,
                "charCount", Math.min(500, text.length())
        );

        return Map.of(
                "filename", filename,
                "format", "TXT",
                "pageCount", 1,
                "meta", Map.of("fallback", true, "extractionMethod", "EMBEDDED_FALLBACK"),
                "chunks", List.of(chunk),
                "extractions", List.of(Map.of(
                        "seq", 1,
                        "entities", List.of(Map.of("name", filename, "type", "OTHER")),
                        "claims", Collections.emptyList(),
                        "events", Collections.emptyList(),
                        "citations", Collections.emptyList(),
                        "trace", Map.of("parsed", false, "latencyMs", 10, "extractionMethod", "EMBEDDED_FALLBACK")
                ))
        );
    }
}
