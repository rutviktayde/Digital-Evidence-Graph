package com.digital.evidencegraph.controller;

import com.digital.evidencegraph.dbms.service.SqlMirrorService;
import com.digital.evidencegraph.model.Project;
import com.digital.evidencegraph.repository.Repositories.*;
import com.digital.evidencegraph.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Slf4j
@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class ProjectController {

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
    private final AnalysisResultRepository analysisRepo;
    private final SqlMirrorService sqlMirrorService;
    private final AuthService authService;
    private final UserRepository userRepo;

    @PostMapping
    public ResponseEntity<Project> createProject(@RequestBody Project project) {
        if (project.getName() == null || project.getName().isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        if (project.getUserId() == null || project.getUserId().isBlank()) {
            project.setUserId("user_default");
        } else {
            // If user passed a username instead of an ID, resolve to ID
            userRepo.findByUsernameIgnoreCase(project.getUserId())
                    .ifPresent(u -> project.setUserId(u.getId()));
        }
        project.setGraphVersion(1);
        project.setDirty(false);
        project.setStatus("ACTIVE");
        project.setCreatedAt(Instant.now());
        project.setUpdatedAt(Instant.now());

        Project saved = projectRepo.save(project);
        sqlMirrorService.syncProject(saved);

        // Sync into User's hierarchical document
        authService.syncUserProjectDataEntities(saved.getUserId(), saved.getId(), saved.getName(), saved.getDescription(), 1);

        log.info("Created new research project: id={}, name={}", saved.getId(), saved.getName());
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping
    public ResponseEntity<List<Project>> listProjects(@RequestParam(required = false) String userId) {
        if (userId == null || userId.isBlank() || "all".equalsIgnoreCase(userId)) {
            return ResponseEntity.ok(projectRepo.findAll().stream()
                    .filter(p -> p.getDeletedAt() == null)
                    .toList());
        }

        List<Project> list = projectRepo.findByUserIdAndDeletedAtIsNull(userId);
        if (list.isEmpty()) {
            // Also check if userId matches a username
            Optional<com.digital.evidencegraph.model.User> userOpt = userRepo.findByUsernameIgnoreCase(userId);
            if (userOpt.isPresent()) {
                list = projectRepo.findByUserIdAndDeletedAtIsNull(userOpt.get().getId());
            }
        }
        return ResponseEntity.ok(list);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Project> getProject(@PathVariable String id) {
        return projectRepo.findByIdAndDeletedAtIsNull(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}")
    public ResponseEntity<Project> updateProject(@PathVariable String id, @RequestBody Project update) {
        return projectRepo.findByIdAndDeletedAtIsNull(id)
                .map(existing -> {
                    if (update.getName() != null) existing.setName(update.getName());
                    if (update.getDescription() != null) existing.setDescription(update.getDescription());
                    if (update.getTags() != null) existing.setTags(update.getTags());
                    if (update.getStatus() != null) existing.setStatus(update.getStatus());
                    existing.setUpdatedAt(Instant.now());
                    Project saved = projectRepo.save(existing);
                    sqlMirrorService.syncProject(saved);
                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProject(@PathVariable String id) {
        return projectRepo.findById(id)
                .map(p -> {
                    // Soft delete or cascade delete
                    p.setDeletedAt(Instant.now());
                    p.setStatus("ARCHIVED");
                    projectRepo.save(p);
                    log.info("Archived project id={}", id);
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }
}
