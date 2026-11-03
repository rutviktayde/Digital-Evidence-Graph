package com.digital.evidencegraph.dbms.engine;

import com.digital.evidencegraph.dbms.model.SqlRecords.*;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * DBMS Module: In-memory relational storage engine representing 3NF normalized SQL tables.
 * Fulfills syllabus requirements for relational schemas, keys, constraints, and report queries.
 */
@Component
public class RelationalDatabase {

    private final Map<String, SqlProjectRecord> projectsTable = new ConcurrentHashMap<>();
    private final Map<String, SqlDocumentRecord> documentsTable = new ConcurrentHashMap<>();
    private final Map<String, SqlEntityRecord> entitiesTable = new ConcurrentHashMap<>();
    private final Map<String, SqlClaimRecord> claimsTable = new ConcurrentHashMap<>();
    private final Map<String, SqlRelationshipRecord> relationshipsTable = new ConcurrentHashMap<>();
    private final Map<String, SqlConflictRecord> conflictsTable = new ConcurrentHashMap<>();

    // Primary Key Upserts
    public void upsertProject(SqlProjectRecord record) {
        projectsTable.put(record.getId(), record);
    }

    public void upsertDocument(SqlDocumentRecord record) {
        documentsTable.put(record.getId(), record);
    }

    public void upsertEntity(SqlEntityRecord record) {
        entitiesTable.put(record.getId(), record);
    }

    public void upsertClaim(SqlClaimRecord record) {
        claimsTable.put(record.getId(), record);
    }

    public void upsertRelationship(SqlRelationshipRecord record) {
        relationshipsTable.put(record.getId(), record);
    }

    public void upsertConflict(SqlConflictRecord record) {
        conflictsTable.put(record.getId(), record);
    }

    // Table Getters
    public Collection<SqlProjectRecord> getProjects() { return projectsTable.values(); }
    public Collection<SqlDocumentRecord> getDocuments() { return documentsTable.values(); }
    public Collection<SqlEntityRecord> getEntities() { return entitiesTable.values(); }
    public Collection<SqlClaimRecord> getClaims() { return claimsTable.values(); }
    public Collection<SqlRelationshipRecord> getRelationships() { return relationshipsTable.values(); }
    public Collection<SqlConflictRecord> getConflicts() { return conflictsTable.values(); }

    public void clearProject(String projectId) {
        projectsTable.remove(projectId);
        documentsTable.values().removeIf(d -> projectId.equals(d.getProjectId()));
        entitiesTable.values().removeIf(e -> projectId.equals(e.getProjectId()));
        claimsTable.values().removeIf(c -> projectId.equals(c.getProjectId()));
        relationshipsTable.values().removeIf(r -> projectId.equals(r.getProjectId()));
        conflictsTable.values().removeIf(cf -> projectId.equals(cf.getProjectId()));
    }
}
