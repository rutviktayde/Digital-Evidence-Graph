package com.digital.evidencegraph.controller;

import com.digital.evidencegraph.dbms.service.SqlMirrorService;
import com.digital.evidencegraph.model.Claim;
import com.digital.evidencegraph.model.Conflict;
import com.digital.evidencegraph.repository.Repositories.ClaimRepository;
import com.digital.evidencegraph.repository.Repositories.ConflictRepository;
import com.digital.evidencegraph.repository.Repositories.ProjectRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class ClaimController {

    private final ClaimRepository claimRepo;
    private final ConflictRepository conflictRepo;
    private final ProjectRepository projectRepo;
    private final SqlMirrorService sqlMirrorService;

    @GetMapping("/projects/{projectId}/claims")
    public ResponseEntity<List<Claim>> getClaims(@PathVariable String projectId) {
        return ResponseEntity.ok(claimRepo.findByProjectId(projectId));
    }

    @PostMapping("/projects/{projectId}/claims")
    public ResponseEntity<Claim> createManualClaim(@PathVariable String projectId, @RequestBody Claim claim) {
        claim.setProjectId(projectId);
        claim.setOrigin("MANUAL");
        claim.setLocked(true);

        Claim saved = claimRepo.save(claim);
        sqlMirrorService.syncClaim(saved);
        markProjectDirty(projectId);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PutMapping("/claims/{claimId}")
    public ResponseEntity<Claim> updateClaim(@PathVariable String claimId, @RequestBody Claim update) {
        return claimRepo.findById(claimId)
                .map(existing -> {
                    if (update.getText() != null) existing.setText(update.getText());
                    if (update.getSubjectId() != null) existing.setSubjectId(update.getSubjectId());
                    if (update.getPredicate() != null) existing.setPredicate(update.getPredicate());
                    if (update.getObjectId() != null) existing.setObjectId(update.getObjectId());
                    if (update.getPolarity() != null) existing.setPolarity(update.getPolarity());
                    if (update.getConfidence() > 0) existing.setConfidence(update.getConfidence());
                    existing.setOrigin("MANUAL");
                    existing.setLocked(true);

                    Claim saved = claimRepo.save(existing);
                    sqlMirrorService.syncClaim(saved);
                    markProjectDirty(saved.getProjectId());
                    return ResponseEntity.ok(saved);
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/claims/{claimId}")
    public ResponseEntity<Void> deleteClaim(@PathVariable String claimId) {
        return claimRepo.findById(claimId)
                .map(c -> {
                    claimRepo.deleteById(claimId);
                    markProjectDirty(c.getProjectId());
                    return ResponseEntity.noContent().<Void>build();
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/projects/{projectId}/conflicts")
    public ResponseEntity<List<Conflict>> getConflicts(@PathVariable String projectId) {
        return ResponseEntity.ok(conflictRepo.findByProjectId(projectId));
    }

    @PatchMapping("/conflicts/{conflictId}/status")
    public ResponseEntity<Conflict> updateConflictStatus(
            @PathVariable String conflictId,
            @RequestBody Map<String, String> payload) {
        return conflictRepo.findById(conflictId)
                .map(existing -> {
                    if (payload.containsKey("status")) {
                        existing.setStatus(payload.get("status"));
                    }
                    if (payload.containsKey("reviewerNote")) {
                        existing.setReviewerNote(payload.get("reviewerNote"));
                    }
                    Conflict saved = conflictRepo.save(existing);
                    sqlMirrorService.syncConflict(saved);
                    return ResponseEntity.ok(saved);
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
