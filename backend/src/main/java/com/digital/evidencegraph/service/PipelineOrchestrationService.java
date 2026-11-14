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
import org.springframework.core.io.Resource;
import org.springframework.data.mongodb.gridfs.GridFsResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.io.InputStream;
import java.time.Instant;
import java.util.*;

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

    private final GridFsStorageService gridFsStorageService;
    private final ConflictDetector conflictDetector;
    private final SqlMirrorService sqlMirrorService;
    private final AuthService authService;

    @Value("${extraction.service.url:http://localhost:8000}")
    private String extractionServiceUrl;

    /**
     * Executes the end-to-end evidence graph pipeline.
     * Supports both initial project ingestion and incremental "Research More!" passes.
     */
    public Run executePipeline(String projectId, String trigger, List<String> documentIds) {
        log.info("Starting pipeline execution for project {}. Trigger: {}", projectId, trigger);

        Project project = projectRepo.findById(projectId)
                .orElseThrow(() -> new IllegalArgumentException("Project not found: " + projectId));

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
            List<DocumentMetadata> docsToProcess;
            if (documentIds != null && !documentIds.isEmpty()) {
                docsToProcess = docRepo.findAllById(documentIds);
            } else {
                docsToProcess = docRepo.findByProjectIdAndDeletedAtIsNull(projectId);
            }

            // Build Trie and UnionFind for entity resolution
            List<Entity> existingEntities = entityRepo.findByProjectId(projectId);
            Trie aliasTrie = new Trie();
            UnionFind<String> dsu = new UnionFind<>();
            Map<String, Entity> entityMap = new HashMap<>();

            for (Entity e : existingEntities) {
                aliasTrie.insert(e.getCanonicalName(), e.getId(), e.getCanonicalName());
                entityMap.put(e.getId(), e);
                dsu.add(e.getId());
                if (e.getAliases() != null) {
                    for (String alias : e.getAliases()) {
                        aliasTrie.insert(alias, e.getId(), e.getCanonicalName());
                    }
                }
            }

            int chunksCount = 0;
            int newEntitiesCount = 0;
            int claimsCount = 0;

            for (DocumentMetadata doc : docsToProcess) {
                if ("ANALYZED".equals(doc.getStatus()) && !"RESEARCH_MORE".equals(trigger)) {
                    continue;
                }

                doc.setStatus("EXTRACTING");
                docRepo.save(doc);

                // 1. Fetch file from GridFS
                GridFsResource fileResource = gridFsStorageService.getFile(doc.getFile().getGridfsId());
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

                // 3. Persist Chunks
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> rawChunks = (List<Map<String, Object>>) extractionResult.get("chunks");
                Map<Integer, String> seqToChunkId = new HashMap<>();

                for (Map<String, Object> rc : rawChunks) {
                    int seq = (int) rc.get("seq");
                    Chunk chunk = Chunk.builder()
                            .projectId(projectId)
                            .documentId(doc.getId())
                            .seq(seq)
                            .kind((String) rc.getOrDefault("kind", "PARAGRAPH"))
                            .text((String) rc.get("text"))
                            .charCount((int) rc.getOrDefault("charCount", 0))
                            .build();

                    Chunk savedChunk = chunkRepo.save(chunk);
                    seqToChunkId.put(seq, savedChunk.getId());
                    chunksCount++;
                }

                // 4. Process Extractions (Entities, Claims, Mentions)
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> extractions = (List<Map<String, Object>>) extractionResult.get("extractions");
                if (extractions != null) {
                    for (Map<String, Object> ext : extractions) {
                        int chunkSeq = (int) ext.get("seq");
                        String chunkId = seqToChunkId.get(chunkSeq);

                        // Entities
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> rawEntities = (List<Map<String, Object>>) ext.get("entities");
                        if (rawEntities != null) {
                            for (Map<String, Object> re : rawEntities) {
                                String name = (String) re.get("name");
                                String type = (String) re.getOrDefault("type", "OTHER");
                                if (name == null || name.isBlank()) continue;

                                Optional<String> matchedId = aliasTrie.searchExact(name);
                                Entity entity;

                                if (matchedId.isPresent() && entityMap.containsKey(matchedId.get())) {
                                    entity = entityMap.get(matchedId.get());
                                    // Update metrics
                                    entity.getMetrics().setMentionCount(entity.getMetrics().getMentionCount() + 1);
                                } else {
                                    entity = Entity.builder()
                                            .projectId(projectId)
                                            .canonicalName(name)
                                            .type(type)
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
                                    aliasTrie.insert(name, entity.getId(), name);
                                    dsu.add(entity.getId());
                                    newEntitiesCount++;
                                    sqlMirrorService.syncEntity(entity);
                                }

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

                        // Claims
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> rawClaims = (List<Map<String, Object>>) ext.get("claims");
                        if (rawClaims != null) {
                            for (Map<String, Object> rc : rawClaims) {
                                String subj = (String) rc.get("subject");
                                String pred = (String) rc.get("predicate");
                                String obj = (String) rc.get("object");
                                String exactSpan = (String) rc.get("exact_span");

                                if (subj == null || pred == null) continue;

                                Optional<String> subjId = aliasTrie.searchExact(subj);
                                Optional<String> objId = obj != null ? aliasTrie.searchExact(obj) : Optional.empty();

                                Claim claim = Claim.builder()
                                        .projectId(projectId)
                                        .documentId(doc.getId())
                                        .chunkId(chunkId)
                                        .text(exactSpan != null ? exactSpan : subj + " " + pred + " " + obj)
                                        .subjectId(subjId.orElse(subj))
                                        .predicate(pred)
                                        .objectId(objId.orElse(obj))
                                        .polarity((String) rc.getOrDefault("polarity", "POSITIVE"))
                                        .confidence(0.9)
                                        .runId(savedRun.getId())
                                        .origin("AI")
                                        .build();

                                Claim savedClaim = claimRepo.save(claim);
                                claimsCount++;
                                sqlMirrorService.syncClaim(savedClaim);

                                // Save Evidence
                                Evidence ev = Evidence.builder()
                                        .projectId(projectId)
                                        .claimId(savedClaim.getId())
                                        .documentId(doc.getId())
                                        .chunkId(chunkId)
                                        .kind("SUPPORTS")
                                        .score(0.9)
                                        .excerpt(exactSpan)
                                        .runId(savedRun.getId())
                                        .build();
                                evidenceRepo.save(ev);
                            }
                        }

                        // Trace
                        @SuppressWarnings("unchecked")
                        Map<String, Object> rawTrace = (Map<String, Object>) ext.get("trace");
                        if (rawTrace != null) {
                            ExtractionTrace trace = ExtractionTrace.builder()
                                    .runId(savedRun.getId())
                                    .documentId(doc.getId())
                                    .chunkId(chunkId)
                                    .promptVersion((String) rawTrace.getOrDefault("promptVersion", "v1.0"))
                                    .rawOutput((String) rawTrace.get("rawOutput"))
                                    .parsed((boolean) rawTrace.getOrDefault("parsed", true))
                                    .parseError((String) rawTrace.get("parseError"))
                                    .latencyMs(rawTrace.get("latencyMs") instanceof Number n ? n.longValue() : 0L)
                                    .createdAt(Instant.now())
                                    .build();
                            traceRepo.save(trace);
                        }
                    }
                }

                doc.setStatus("ANALYZED");
                doc.setUpdatedAt(Instant.now());
                docRepo.save(doc);
                sqlMirrorService.syncDocument(doc);
            }

            // 5. Run Polymorphic Conflict Detection
            List<Claim> allClaims = claimRepo.findByProjectId(projectId);
            List<Conflict> detectedConflicts = conflictDetector.detectConflicts(allClaims, Collections.emptyMap());
            for (Conflict cf : detectedConflicts) {
                conflictRepo.save(cf);
                sqlMirrorService.syncConflict(cf);
            }

            // 6. Build & Persist Graph Relationships
            relRepo.deleteByProjectId(projectId);
            for (Claim c : allClaims) {
                if (c.getSubjectId() != null && c.getObjectId() != null) {
                    Relationship rel = Relationship.builder()
                            .projectId(projectId)
                            .from(new Relationship.NodeReference("ENTITY", c.getSubjectId()))
                            .to(new Relationship.NodeReference("ENTITY", c.getObjectId()))
                            .type(c.getPredicate())
                            .directed(true)
                            .confidence(c.getConfidence())
                            .weight(Math.max(0.05, 1.0 - c.getConfidence()))
                            .supportingClaimIds(List.of(c.getId()))
                            .documentIds(List.of(c.getDocumentId()))
                            .derivation("EXTRACTED")
                            .runId(savedRun.getId())
                            .build();

                    relRepo.save(rel);
                    sqlMirrorService.syncRelationship(rel);
                }
            }

            // 7. Update Project Status & Stats
            project.setStatus("ACTIVE");
            project.setGraphVersion(project.getGraphVersion() + 1);
            project.setDirty(false);
            project.setStats(Project.ProjectStats.builder()
                    .documents((int) docRepo.findByProjectIdAndDeletedAtIsNull(projectId).size())
                    .entities((int) entityRepo.findByProjectId(projectId).size())
                    .claims(allClaims.size())
                    .conflicts(detectedConflicts.size())
                    .build());
            project.setUpdatedAt(Instant.now());
            projectRepo.save(project);
            sqlMirrorService.syncProject(project);

            // Sync hierarchical Data Entities into User document in MongoDB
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
                    .conflicts(detectedConflicts.size())
                    .build());
            return runRepo.save(savedRun);

        } catch (Exception ex) {
            log.error("Pipeline run failed for project {}: {}", projectId, ex.getMessage(), ex);
            savedRun.setStatus("FAILED");
            savedRun.setError(ex.getMessage());
            savedRun.setFinishedAt(Instant.now());
            project.setStatus("ACTIVE");
            projectRepo.save(project);
            return runRepo.save(savedRun);
        }
    }

    private Map<String, Object> callExtractionService(String filename, byte[] fileBytes, String mime) {
        try {
            // --------------------------------------------------------------------- //
            // 1️⃣  Build RestTemplate with explicit time‑outs (15 s connect, 120 s read)
            // --------------------------------------------------------------------- //
            org.springframework.http.client.SimpleClientHttpRequestFactory requestFactory =
                    new org.springframework.http.client.SimpleClientHttpRequestFactory();
            requestFactory.setConnectTimeout(15_000);   // 15 seconds
            requestFactory.setReadTimeout(120_000);    // 120 seconds
            org.springframework.web.client.RestTemplate restTemplate =
                    new org.springframework.web.client.RestTemplate(requestFactory);

            // --------------------------------------------------------------------- //
            // 2️⃣  Build request payload – contract unchanged (filename, mime, content_base64)
            // --------------------------------------------------------------------- //
            String base64Content = Base64.getEncoder().encodeToString(fileBytes);
            java.util.Map<String, Object> request = new java.util.HashMap<>();
            request.put("filename", filename);
            request.put("mime", mime != null ? mime : "application/octet-stream");
            request.put("content_base64", base64Content);

            // --------------------------------------------------------------------- //
            // 3️⃣  Log request metadata (no payload data!)
            // --------------------------------------------------------------------- //
            String targetUrl = extractionServiceUrl + "/api/extract";
            log.info("Calling extraction service at {} for file '{}' (size {} bytes)",
                    targetUrl, filename, fileBytes.length);

            org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
            headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
            org.springframework.http.HttpEntity<java.util.Map<String, Object>> entity =
                    new org.springframework.http.HttpEntity<>(request, headers);

            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> response = restTemplate.postForObject(
                    targetUrl,
                    entity,
                    java.util.Map.class);

            // --------------------------------------------------------------------- //
            // 4️⃣  Log a concise view of the successful response (keys only)
            // --------------------------------------------------------------------- //
            if (response != null) {
                log.debug("Extraction service returned keys: {}", response.keySet());
            } else {
                log.debug("Extraction service returned a null response");
            }

            return response;
        } catch (Exception ex) {
            // --------------------------------------------------------------------- //
            // 5️⃣  Full exception + stack trace before falling back
            // --------------------------------------------------------------------- //
            log.warn("Extraction service call FAILED for file '{}'", filename, ex);
            return runEmbeddedFallback(filename, fileBytes);
        }
    }

    private Map<String, Object> runEmbeddedFallback(String filename, byte[] fileBytes) {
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
                "meta", Map.of("fallback", true),
                "chunks", List.of(chunk),
                "extractions", List.of(Map.of(
                        "seq", 1,
                        "entities", List.of(Map.of("name", filename, "type", "OTHER")),
                        "claims", Collections.emptyList(),
                        "events", Collections.emptyList(),
                        "citations", Collections.emptyList(),
                        "trace", Map.of("parsed", true, "latencyMs", 10)
                ))
        );
    }
}
