package com.digital.evidencegraph.dbms.service;

import com.digital.evidencegraph.dbms.engine.RelationalDatabase;
import com.digital.evidencegraph.dbms.model.SqlRecords.*;
import com.digital.evidencegraph.model.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SqlMirrorService {

    private final RelationalDatabase db;

    public void syncProject(Project project) {
        if (project == null) return;
        db.upsertProject(SqlProjectRecord.builder()
                .id(project.getId())
                .userId(project.getUserId())
                .name(project.getName())
                .status(project.getStatus())
                .graphVersion(project.getGraphVersion())
                .createdAt(project.getCreatedAt() != null ? project.getCreatedAt() : Instant.now())
                .build());
    }

    public void syncDocument(DocumentMetadata doc) {
        if (doc == null) return;
        db.upsertDocument(SqlDocumentRecord.builder()
                .id(doc.getId())
                .projectId(doc.getProjectId())
                .title(doc.getTitle())
                .format(doc.getFormat())
                .sizeBytes(doc.getSizeBytes())
                .sha256(doc.getSha256())
                .userWeight(doc.getUserWeight())
                .createdAt(doc.getCreatedAt() != null ? doc.getCreatedAt() : Instant.now())
                .build());
    }

    public void syncEntity(Entity entity) {
        if (entity == null) return;
        db.upsertEntity(SqlEntityRecord.builder()
                .id(entity.getId())
                .projectId(entity.getProjectId())
                .canonicalName(entity.getCanonicalName())
                .entityType(entity.getType())
                .mentionCount(entity.getMetrics() != null ? entity.getMetrics().getMentionCount() : 0)
                .avgConfidence(entity.getMetrics() != null ? entity.getMetrics().getAvgConfidence() : 0.0)
                .degree(entity.getMetrics() != null ? entity.getMetrics().getDegree() : 0)
                .build());
    }

    public void syncClaim(Claim claim) {
        if (claim == null) return;
        db.upsertClaim(SqlClaimRecord.builder()
                .id(claim.getId())
                .projectId(claim.getProjectId())
                .documentId(claim.getDocumentId())
                .subjectId(claim.getSubjectId())
                .predicate(claim.getPredicate())
                .objectId(claim.getObjectId())
                .polarity(claim.getPolarity())
                .confidence(claim.getConfidence())
                .build());
    }

    public void syncRelationship(Relationship rel) {
        if (rel == null) return;
        db.upsertRelationship(SqlRelationshipRecord.builder()
                .id(rel.getId())
                .projectId(rel.getProjectId())
                .fromId(rel.getFrom() != null ? rel.getFrom().getId() : null)
                .toId(rel.getTo() != null ? rel.getTo().getId() : null)
                .relType(rel.getType())
                .confidence(rel.getConfidence())
                .weight(rel.getWeight())
                .build());
    }

    public void syncConflict(Conflict conflict) {
        if (conflict == null) return;
        db.upsertConflict(SqlConflictRecord.builder()
                .id(conflict.getId())
                .projectId(conflict.getProjectId())
                .claimAId(conflict.getClaimAId())
                .claimBId(conflict.getClaimBId())
                .ruleId(conflict.getRuleId())
                .severity(conflict.getSeverity())
                .status(conflict.getStatus())
                .build());
    }

    /**
     * Generates normalized 3NF ANSI SQL Schema DDL.
     */
    public String generateSchemaDdl() {
        return """
            -- =========================================================================
            -- Digital Evidence Graph - 3NF Relational Schema (DBMS Academic Requirement)
            -- Normalization: 1NF, 2NF, 3NF satisfied (Atomic types, PK dependencies, No transitive functional dependencies)
            -- =========================================================================

            CREATE TABLE IF NOT EXISTS sql_projects (
                id VARCHAR(64) PRIMARY KEY,
                user_id VARCHAR(64),
                name VARCHAR(255) NOT NULL,
                status VARCHAR(32) DEFAULT 'ACTIVE',
                graph_version INT DEFAULT 1,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            );

            CREATE TABLE IF NOT EXISTS sql_documents (
                id VARCHAR(64) PRIMARY KEY,
                project_id VARCHAR(64) NOT NULL,
                title VARCHAR(255) NOT NULL,
                format VARCHAR(16) NOT NULL,
                size_bytes BIGINT NOT NULL,
                sha256 VARCHAR(64) NOT NULL,
                user_weight DOUBLE PRECISION DEFAULT 0.5,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                CONSTRAINT fk_doc_project FOREIGN KEY (project_id) REFERENCES sql_projects(id) ON DELETE CASCADE
            );

            CREATE TABLE IF NOT EXISTS sql_entities (
                id VARCHAR(64) PRIMARY KEY,
                project_id VARCHAR(64) NOT NULL,
                canonical_name VARCHAR(255) NOT NULL,
                entity_type VARCHAR(64) NOT NULL,
                mention_count INT DEFAULT 0,
                avg_confidence DOUBLE PRECISION DEFAULT 0.0,
                degree INT DEFAULT 0,
                CONSTRAINT fk_entity_project FOREIGN KEY (project_id) REFERENCES sql_projects(id) ON DELETE CASCADE
            );

            CREATE TABLE IF NOT EXISTS sql_claims (
                id VARCHAR(64) PRIMARY KEY,
                project_id VARCHAR(64) NOT NULL,
                document_id VARCHAR(64) NOT NULL,
                subject_id VARCHAR(64) NOT NULL,
                predicate VARCHAR(128) NOT NULL,
                object_id VARCHAR(64),
                polarity VARCHAR(16) DEFAULT 'POSITIVE',
                confidence DOUBLE PRECISION DEFAULT 0.8,
                CONSTRAINT fk_claim_project FOREIGN KEY (project_id) REFERENCES sql_projects(id) ON DELETE CASCADE,
                CONSTRAINT fk_claim_document FOREIGN KEY (document_id) REFERENCES sql_documents(id) ON DELETE CASCADE,
                CONSTRAINT fk_claim_subject FOREIGN KEY (subject_id) REFERENCES sql_entities(id) ON DELETE CASCADE
            );

            CREATE TABLE IF NOT EXISTS sql_relationships (
                id VARCHAR(64) PRIMARY KEY,
                project_id VARCHAR(64) NOT NULL,
                from_id VARCHAR(64) NOT NULL,
                to_id VARCHAR(64) NOT NULL,
                rel_type VARCHAR(128) NOT NULL,
                confidence DOUBLE PRECISION NOT NULL,
                weight DOUBLE PRECISION NOT NULL,
                CONSTRAINT fk_rel_project FOREIGN KEY (project_id) REFERENCES sql_projects(id) ON DELETE CASCADE
            );

            CREATE TABLE IF NOT EXISTS sql_conflicts (
                id VARCHAR(64) PRIMARY KEY,
                project_id VARCHAR(64) NOT NULL,
                claim_a_id VARCHAR(64) NOT NULL,
                claim_b_id VARCHAR(64) NOT NULL,
                rule_id VARCHAR(128) NOT NULL,
                severity VARCHAR(32) DEFAULT 'MEDIUM',
                status VARCHAR(32) DEFAULT 'OPEN',
                CONSTRAINT fk_conf_project FOREIGN KEY (project_id) REFERENCES sql_projects(id) ON DELETE CASCADE,
                CONSTRAINT fk_conf_claim_a FOREIGN KEY (claim_a_id) REFERENCES sql_claims(id) ON DELETE CASCADE,
                CONSTRAINT fk_conf_claim_b FOREIGN KEY (claim_b_id) REFERENCES sql_claims(id) ON DELETE CASCADE
            );

            -- Relational Indexes for query optimization
            CREATE INDEX IF NOT EXISTS idx_entity_proj ON sql_entities(project_id, canonical_name);
            CREATE INDEX IF NOT EXISTS idx_claims_subj ON sql_claims(project_id, subject_id, predicate);
            CREATE INDEX IF NOT EXISTS idx_rel_from_to ON sql_relationships(from_id, to_id);
            """;
    }

    /**
     * Generates executable SQL INSERT statements for any project.
     */
    public String generateSqlDump(String projectId) {
        StringBuilder sb = new StringBuilder();
        sb.append("-- SQL Dump for Project: ").append(projectId).append("\n\n");

        for (SqlDocumentRecord doc : db.getDocuments()) {
            if (projectId.equals(doc.getProjectId())) {
                sb.append(String.format(
                    "INSERT INTO sql_documents (id, project_id, title, format, size_bytes, sha256, user_weight) " +
                    "VALUES ('%s', '%s', '%s', '%s', %d, '%s', %f);\n",
                    doc.getId(), doc.getProjectId(), escapeSql(doc.getTitle()), doc.getFormat(),
                    doc.getSizeBytes(), doc.getSha256(), doc.getUserWeight()
                ));
            }
        }

        for (SqlEntityRecord entity : db.getEntities()) {
            if (projectId.equals(entity.getProjectId())) {
                sb.append(String.format(
                    "INSERT INTO sql_entities (id, project_id, canonical_name, entity_type, mention_count, avg_confidence, degree) " +
                    "VALUES ('%s', '%s', '%s', '%s', %d, %f, %d);\n",
                    entity.getId(), entity.getProjectId(), escapeSql(entity.getCanonicalName()),
                    entity.getEntityType(), entity.getMentionCount(), entity.getAvgConfidence(), entity.getDegree()
                ));
            }
        }

        for (SqlClaimRecord claim : db.getClaims()) {
            if (projectId.equals(claim.getProjectId())) {
                sb.append(String.format(
                    "INSERT INTO sql_claims (id, project_id, document_id, subject_id, predicate, object_id, polarity, confidence) " +
                    "VALUES ('%s', '%s', '%s', '%s', '%s', %s, '%s', %f);\n",
                    claim.getId(), claim.getProjectId(), claim.getDocumentId(), claim.getSubjectId(),
                    escapeSql(claim.getPredicate()), claim.getObjectId() != null ? "'" + claim.getObjectId() + "'" : "NULL",
                    claim.getPolarity(), claim.getConfidence()
                ));
            }
        }

        return sb.toString();
    }

    private String escapeSql(String val) {
        if (val == null) return "";
        return val.replace("'", "''");
    }
}
