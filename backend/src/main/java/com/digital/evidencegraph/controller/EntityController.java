package com.digital.evidencegraph.controller;

import com.digital.evidencegraph.dbms.service.SqlMirrorService;
import com.digital.evidencegraph.model.Entity;
import com.digital.evidencegraph.model.Project;
import com.digital.evidencegraph.repository.Repositories.EntityRepository;
import com.digital.evidencegraph.repository.Repositories.ProjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class EntityController {

    private final EntityRepository entityRepo;
    private final ProjectRepository projectRepo;
    private final SqlMirrorService sqlMirrorService;

    @GetMapping("/projects/{projectId}/entities")
    public ResponseEntity<List<Entity>> getEntities(@PathVariable String projectId) {
        return ResponseEntity.ok(entityRepo.findByProjectId(projectId));
    }

    @PostMapping("/projects/{projectId}/entities")
    public ResponseEntity<Entity> createManualEntity(@PathVariable String projectId, @RequestBody Entity entity) {
        entity.setProjectId(projectId);
        entity.setOrigin("MANUAL");
        entity.setLocked(true); // Locked from AI overwrites
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(Instant.now());

        Entity saved = entityRepo.save(entity);
        sqlMirrorService.syncEntity(saved);

        // Flag project dirty for recompute
        markProjectDirty(projectId);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PutMapping("/entities/{entityId}")
    public ResponseEntity<Entity> updateEntity(@PathVariable String entityId, @RequestBody Entity update) {
        return entityRepo.findById(entityId)
                .map(existing -> {
                    if (update.getCanonicalName() != null) existing.setCanonicalName(update.getCanonicalName());
                    if (update.getType() != null) existing.setType(update.getType());
                    if (update.getAliases() != null) existing.setAliases(update.getAliases());
                    if (update.getAttributes() != null) existing.setAttributes(update.getAttributes());
                    existing.setOrigin("MANUAL");
                    existing.setLocked(true); // User manual edit in UI or Compass locks the record
                    existing.setUpdatedAt(Instant.now());

                    Entity saved = entityRepo.save(existing);
                    sqlMirrorService.syncEntity(saved);
                    markProjectDirty(saved.getProjectId());
                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/entities/{entityId}")
    public ResponseEntity<Void> deleteEntity(@PathVariable String entityId) {
        return entityRepo.findById(entityId)
                .map(entity -> {
                    entityRepo.deleteById(entityId);
                    markProjectDirty(entity.getProjectId());
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    private void markProjectDirty(String projectId) {
        projectRepo.findById(projectId).ifPresent(p -> {
            p.setDirty(true);
            projectRepo.save(p);
        });
    }
}
