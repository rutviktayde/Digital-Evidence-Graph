package com.digital.evidencegraph.controller;

import com.digital.evidencegraph.dbms.engine.RelationalDatabase;
import com.digital.evidencegraph.dbms.service.SqlMirrorService;
import com.digital.evidencegraph.dbms.service.SqlReportService;
import com.digital.evidencegraph.model.*;
import com.digital.evidencegraph.repository.Repositories.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/dbms")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class DbmsReportController {

    private final SqlReportService reportService;
    private final SqlMirrorService mirrorService;
    private final RelationalDatabase relationalDb;

    private final ProjectRepository projectRepo;
    private final DocumentRepository docRepo;
    private final EntityRepository entityRepo;
    private final ClaimRepository claimRepo;
    private final RelationshipRepository relRepo;
    private final ConflictRepository conflictRepo;

    @GetMapping("/reports/{projectId}")
    public ResponseEntity<SqlReportService.DbmsReportResponse> getProjectReports(@PathVariable String projectId) {
        hydrateProjectFromMongo(projectId);
        return ResponseEntity.ok(reportService.generateComprehensiveReport(projectId));
    }

    @GetMapping(value = "/schema", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> getRelationalSchemaDdl() {
        return ResponseEntity.ok(mirrorService.generateSchemaDdl());
    }

    @GetMapping(value = "/dump/{projectId}", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> getSqlDump(@PathVariable String projectId) {
        hydrateProjectFromMongo(projectId);
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=project_" + projectId + "_dump.sql");
        return ResponseEntity.ok()
                .headers(headers)
                .body(mirrorService.generateSqlDump(projectId));
    }

    /**
     * Ensures the in-memory 3NF relational mirror reflects MongoDB state for the given project,
     * including after backend restarts or manual edits.
     */
    private void hydrateProjectFromMongo(String projectId) {
        if (projectId == null || projectId.isBlank()) return;
        relationalDb.clearProject(projectId);
        projectRepo.findById(projectId).ifPresent(mirrorService::syncProject);

        List<DocumentMetadata> docs = docRepo.findByProjectIdAndDeletedAtIsNull(projectId);
        if (docs != null) docs.forEach(mirrorService::syncDocument);

        List<Entity> entities = entityRepo.findByProjectId(projectId);
        if (entities != null) entities.forEach(mirrorService::syncEntity);

        List<Claim> claims = claimRepo.findByProjectId(projectId);
        if (claims != null) claims.forEach(mirrorService::syncClaim);

        List<Relationship> rels = relRepo.findByProjectId(projectId);
        if (rels != null) rels.forEach(mirrorService::syncRelationship);

        List<Conflict> conflicts = conflictRepo.findByProjectId(projectId);
        if (conflicts != null) conflicts.forEach(mirrorService::syncConflict);
    }
}
