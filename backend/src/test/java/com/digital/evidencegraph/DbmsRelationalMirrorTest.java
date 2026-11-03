package com.digital.evidencegraph;

import com.digital.evidencegraph.dbms.engine.RelationalDatabase;
import com.digital.evidencegraph.dbms.service.SqlMirrorService;
import com.digital.evidencegraph.dbms.service.SqlReportService;
import com.digital.evidencegraph.model.*;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class DbmsRelationalMirrorTest {

    @Test
    public void testSqlMirrorAndReportGeneration() {
        RelationalDatabase db = new RelationalDatabase();
        SqlMirrorService mirrorService = new SqlMirrorService(db);
        SqlReportService reportService = new SqlReportService(db);

        String projectId = "p_test_1";
        Project project = Project.builder().id(projectId).name("Acme Probe").build();
        DocumentMetadata doc = DocumentMetadata.builder()
                .id("d_1").projectId(projectId).title("report.pdf").format("PDF").sizeBytes(1024).sha256("hash1").build();
        Entity entity = Entity.builder()
                .id("e_1").projectId(projectId).canonicalName("Acme Corp").type("ORGANIZATION")
                .metrics(Entity.EntityMetrics.builder().degree(5).avgConfidence(0.95).mentionCount(12).build())
                .build();
        Claim claim = Claim.builder()
                .id("c_1").projectId(projectId).documentId("d_1").subjectId("e_1").predicate("LAUNCHED")
                .confidence(0.92).polarity("POSITIVE")
                .build();
        Conflict conflict = Conflict.builder()
                .id("cf_1").projectId(projectId).claimAId("c_1").claimBId("c_2").ruleId("FunctionalPredicateRule")
                .severity("HIGH").status("OPEN")
                .build();

        mirrorService.syncProject(project);
        mirrorService.syncDocument(doc);
        mirrorService.syncEntity(entity);
        mirrorService.syncClaim(claim);
        mirrorService.syncConflict(conflict);

        // Verify ANSI SQL DDL
        String ddl = mirrorService.generateSchemaDdl();
        assertTrue(ddl.contains("CREATE TABLE IF NOT EXISTS sql_projects"));
        assertTrue(ddl.contains("CREATE TABLE IF NOT EXISTS sql_documents"));

        // Verify SQL Dump
        String dump = mirrorService.generateSqlDump(projectId);
        assertTrue(dump.contains("INSERT INTO sql_documents"));
        assertTrue(dump.contains("INSERT INTO sql_entities"));

        // Verify SQL Reports
        SqlReportService.DbmsReportResponse report = reportService.generateComprehensiveReport(projectId);
        assertEquals(1, report.getEntityDistribution().size());
        assertEquals("ORGANIZATION", report.getEntityDistribution().get(0).getEntityType());
        assertEquals(1, report.getDocumentMetrics().size());
        assertEquals("report.pdf", report.getDocumentMetrics().get(0).getTitle());
        assertEquals(1, report.getDocumentMetrics().get(0).getClaimCount());
    }
}
