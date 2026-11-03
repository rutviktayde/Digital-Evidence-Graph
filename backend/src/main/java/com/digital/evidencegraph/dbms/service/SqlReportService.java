package com.digital.evidencegraph.dbms.service;

import com.digital.evidencegraph.dbms.engine.RelationalDatabase;
import com.digital.evidencegraph.dbms.model.SqlRecords.*;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SqlReportService {

    private final RelationalDatabase db;

    @Data
    @Builder
    public static class EntityDistributionRow {
        private String entityType;
        private long count;
        private double avgDegree;
        private double avgConfidence;
    }

    @Data
    @Builder
    public static class DocumentMetricsRow {
        private String documentId;
        private String title;
        private String format;
        private long claimCount;
        private double avgClaimConfidence;
    }

    @Data
    @Builder
    public static class ConflictSummaryRow {
        private String ruleId;
        private String severity;
        private String status;
        private long count;
    }

    @Data
    @Builder
    public static class DbmsReportResponse {
        private String projectId;
        private String sqlDialect;
        private List<EntityDistributionRow> entityDistribution;
        private List<DocumentMetricsRow> documentMetrics;
        private List<ConflictSummaryRow> conflictSummary;
        private List<SqlEntityRecord> topEntitiesByDegree;
    }

    /**
     * Executes analytical SQL reports over the normalized relational tables.
     */
    public DbmsReportResponse generateComprehensiveReport(String projectId) {
        // Query 1: Entity Distribution by Type
        Map<String, List<SqlEntityRecord>> entitiesByType = db.getEntities().stream()
                .filter(e -> projectId.equals(e.getProjectId()))
                .collect(Collectors.groupingBy(SqlEntityRecord::getEntityType));

        List<EntityDistributionRow> entityDistribution = entitiesByType.entrySet().stream()
                .map(entry -> EntityDistributionRow.builder()
                        .entityType(entry.getKey())
                        .count(entry.getValue().size())
                        .avgDegree(entry.getValue().stream().mapToInt(SqlEntityRecord::getDegree).average().orElse(0.0))
                        .avgConfidence(entry.getValue().stream().mapToDouble(SqlEntityRecord::getAvgConfidence).average().orElse(0.0))
                        .build())
                .sorted(Comparator.comparingLong(EntityDistributionRow::getCount).reversed())
                .collect(Collectors.toList());

        // Query 2: Document Claim Metrics (Relational JOIN: documents JOIN claims ON d.id = c.document_id)
        List<DocumentMetricsRow> documentMetrics = db.getDocuments().stream()
                .filter(d -> projectId.equals(d.getProjectId()))
                .map(doc -> {
                    List<SqlClaimRecord> docClaims = db.getClaims().stream()
                            .filter(c -> doc.getId().equals(c.getDocumentId()))
                            .toList();
                    double avgConf = docClaims.stream().mapToDouble(SqlClaimRecord::getConfidence).average().orElse(0.0);
                    return DocumentMetricsRow.builder()
                            .documentId(doc.getId())
                            .title(doc.getTitle())
                            .format(doc.getFormat())
                            .claimCount(docClaims.size())
                            .avgClaimConfidence(avgConf)
                            .build();
                })
                .sorted(Comparator.comparingLong(DocumentMetricsRow::getClaimCount).reversed())
                .collect(Collectors.toList());

        // Query 3: Conflict Summary Grouping
        Map<String, Long> conflictGrouping = db.getConflicts().stream()
                .filter(c -> projectId.equals(c.getProjectId()))
                .collect(Collectors.groupingBy(
                        c -> c.getRuleId() + "|" + c.getSeverity() + "|" + c.getStatus(),
                        Collectors.counting()
                ));

        List<ConflictSummaryRow> conflictSummary = conflictGrouping.entrySet().stream()
                .map(entry -> {
                    String[] parts = entry.getKey().split("\\|");
                    return ConflictSummaryRow.builder()
                            .ruleId(parts[0])
                            .severity(parts[1])
                            .status(parts[2])
                            .count(entry.getValue())
                            .build();
                })
                .collect(Collectors.toList());

        // Query 4: Top Entities by Degree Centrality
        List<SqlEntityRecord> topEntities = db.getEntities().stream()
                .filter(e -> projectId.equals(e.getProjectId()))
                .sorted(Comparator.comparingInt(SqlEntityRecord::getDegree).reversed()
                        .thenComparing(Comparator.comparingInt(SqlEntityRecord::getMentionCount).reversed()))
                .limit(10)
                .collect(Collectors.toList());

        return DbmsReportResponse.builder()
                .projectId(projectId)
                .sqlDialect("ANSI SQL-92 / 3NF Relational Mirror")
                .entityDistribution(entityDistribution)
                .documentMetrics(documentMetrics)
                .conflictSummary(conflictSummary)
                .topEntitiesByDegree(topEntities)
                .build();
    }
}
