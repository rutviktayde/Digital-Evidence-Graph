package com.digital.evidencegraph.controller;

import com.digital.evidencegraph.dbms.service.SqlMirrorService;
import com.digital.evidencegraph.model.Chunk;
import com.digital.evidencegraph.model.DocumentMetadata;
import com.digital.evidencegraph.repository.Repositories.*;
import com.digital.evidencegraph.service.GridFsStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.mongodb.gridfs.GridFsResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class DocumentController {

    private final DocumentRepository docRepo;
    private final ChunkRepository chunkRepo;
    private final MentionRepository mentionRepo;
    private final ClaimRepository claimRepo;
    private final EvidenceRepository evidenceRepo;
    private final EvidenceFragmentRepository evidenceFragmentRepo;
    private final GridFsStorageService gridFsStorageService;
    private final SqlMirrorService sqlMirrorService;

    @PostMapping(value = "/projects/{projectId}/documents/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<DocumentMetadata>> uploadDocuments(
            @PathVariable String projectId,
            @RequestParam("files") MultipartFile[] files,
            @RequestParam(value = "userWeight", defaultValue = "0.5") double userWeight) {

        List<DocumentMetadata> uploadedDocs = new ArrayList<>();

        for (MultipartFile file : files) {
            try {
                if (file.isEmpty()) continue;

                String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "document.txt";
                String format = determineFormat(originalName, file.getContentType());
                byte[] bytes = file.getBytes();
                String sha256 = calculateSha256(bytes);

                // Check active (non-deleted) duplicate within same project
                Optional<DocumentMetadata> existing = docRepo.findByProjectIdAndSha256AndDeletedAtIsNull(projectId, sha256);
                if (existing.isPresent()) {
                    log.info("Duplicate active document detected for projectId={}: {}", projectId, originalName);
                    uploadedDocs.add(existing.get());
                    continue;
                }

                Map<String, Object> metadata = Map.of(
                        "projectId", projectId,
                        "originalName", originalName,
                        "format", format,
                        "sizeBytes", file.getSize()
                );
                String gridfsId = gridFsStorageService.storeFile(
                        file.getInputStream(),
                        originalName,
                        file.getContentType(),
                        metadata
                );

                DocumentMetadata doc = DocumentMetadata.builder()
                        .projectId(projectId)
                        .title(originalName)
                        .originalName(originalName)
                        .format(format)
                        .mime(file.getContentType())
                        .sizeBytes(file.getSize())
                        .sha256(sha256)
                        .file(new DocumentMetadata.GridFsRef("fs", gridfsId))
                        .status("UPLOADED")
                        .userWeight(userWeight)
                        .createdAt(Instant.now())
                        .updatedAt(Instant.now())
                        .build();

                DocumentMetadata saved = docRepo.save(doc);
                sqlMirrorService.syncDocument(saved);
                uploadedDocs.add(saved);
                log.info("Successfully uploaded document id={} title={}", saved.getId(), saved.getTitle());

            } catch (Exception e) {
                log.error("Failed to upload file {}: {}", file.getOriginalFilename(), e.getMessage(), e);
            }
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(uploadedDocs);
    }

    @GetMapping("/projects/{projectId}/documents")
    public ResponseEntity<List<DocumentMetadata>> getDocuments(@PathVariable String projectId) {
        return ResponseEntity.ok(docRepo.findByProjectIdAndDeletedAtIsNull(projectId));
    }

    @GetMapping("/documents/{documentId}/chunks")
    public ResponseEntity<List<Chunk>> getDocumentChunks(@PathVariable String documentId) {
        return ResponseEntity.ok(chunkRepo.findByDocumentIdOrderBySeqAsc(documentId));
    }

    @GetMapping("/documents/{documentId}/download")
    public ResponseEntity<InputStreamResource> downloadDocument(@PathVariable String documentId) {
        return docRepo.findById(documentId)
                .map(doc -> {
                    String gridfsId = doc.getFile() != null ? doc.getFile().getGridfsId() : null;
                    if (gridfsId == null) {
                        return ResponseEntity.notFound().<InputStreamResource>build();
                    }
                    GridFsResource resource = gridFsStorageService.getFile(gridfsId);
                    if (resource == null) {
                        return ResponseEntity.notFound().<InputStreamResource>build();
                    }
                    try {
                        HttpHeaders headers = new HttpHeaders();
                        headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + doc.getOriginalName() + "\"");
                        headers.setContentType(MediaType.parseMediaType(doc.getMime() != null ? doc.getMime() : MediaType.APPLICATION_OCTET_STREAM_VALUE));

                        return ResponseEntity.ok()
                                .headers(headers)
                                .contentLength(resource.contentLength())
                                .body(new InputStreamResource(resource.getInputStream()));
                    } catch (Exception e) {
                        log.error("Error streaming document {}: {}", documentId, e.getMessage());
                        return ResponseEntity.internalServerError().<InputStreamResource>build();
                    }
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/documents/{documentId}")
    public ResponseEntity<Void> deleteDocument(@PathVariable String documentId) {
        return docRepo.findById(documentId)
                .map(doc -> {
                    if (doc.getFile() != null && doc.getFile().getGridfsId() != null) {
                        gridFsStorageService.deleteFile(doc.getFile().getGridfsId());
                    }
                    chunkRepo.deleteByDocumentId(documentId);
                    mentionRepo.deleteByDocumentId(documentId);
                    claimRepo.deleteByDocumentId(documentId);
                    evidenceRepo.deleteByDocumentId(documentId);
                    evidenceFragmentRepo.deleteByDocumentId(documentId);
                    doc.setDeletedAt(Instant.now());
                    doc.setStatus("DELETED");
                    docRepo.save(doc);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private String determineFormat(String filename, String mimeType) {
        String lower = filename.toLowerCase();
        if (lower.endsWith(".pdf") || (mimeType != null && mimeType.contains("pdf"))) return "PDF";
        if (lower.endsWith(".docx") || lower.endsWith(".doc")) return "DOCX";
        if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") || lower.endsWith(".tiff") || lower.endsWith(".bmp")) return "IMAGE";
        if (lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".csv") || lower.endsWith(".json") || lower.endsWith(".html") || lower.endsWith(".log")) return "TXT";
        return "OTHER";
    }

    private String calculateSha256(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            return UUID.randomUUID().toString();
        }
    }
}
