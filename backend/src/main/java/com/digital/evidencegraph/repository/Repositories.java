package com.digital.evidencegraph.repository;

import com.digital.evidencegraph.model.*;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

public interface Repositories {

    @Repository
    interface UserRepository extends MongoRepository<User, String> {
        Optional<User> findByUsernameIgnoreCase(String username);
        Optional<User> findByEmailIgnoreCase(String email);
        boolean existsByUsernameIgnoreCase(String username);
        boolean existsByEmailIgnoreCase(String email);
    }

    @Repository
    interface EvidenceFragmentRepository extends MongoRepository<EvidenceFragment, String> {
        Optional<EvidenceFragment> findByProjectIdAndRunIdAndDocumentIdAndChunkIdAndCharStartAndCharEnd(
                String projectId, String runId, String documentId, String chunkId, int charStart, int charEnd);
        long countByRunId(String runId);
        List<EvidenceFragment> findByProjectId(String projectId);
        List<EvidenceFragment> findByDocumentId(String documentId);
        void deleteByDocumentId(String documentId);
    }

    @Repository
    interface ProjectRepository extends MongoRepository<Project, String> {
        List<Project> findByUserIdAndDeletedAtIsNull(String userId);
        Optional<Project> findByIdAndDeletedAtIsNull(String id);
    }

    @Repository
    interface DocumentRepository extends MongoRepository<DocumentMetadata, String> {
        List<DocumentMetadata> findByProjectIdAndDeletedAtIsNull(String projectId);
        Optional<DocumentMetadata> findByProjectIdAndSha256(String projectId, String sha256);
        Optional<DocumentMetadata> findByProjectIdAndSha256AndDeletedAtIsNull(String projectId, String sha256);
        List<DocumentMetadata> findByProjectId(String projectId);
    }

    @Repository
    interface ChunkRepository extends MongoRepository<Chunk, String> {
        List<Chunk> findByDocumentIdOrderBySeqAsc(String documentId);
        List<Chunk> findByProjectId(String projectId);
        void deleteByDocumentId(String documentId);
    }

    @Repository
    interface EntityRepository extends MongoRepository<Entity, String> {
        List<Entity> findByProjectId(String projectId);
        Optional<Entity> findByProjectIdAndCanonicalNameIgnoreCase(String projectId, String canonicalName);
        List<Entity> findByProjectIdAndType(String projectId, String type);
    }

    @Repository
    interface MentionRepository extends MongoRepository<Mention, String> {
        List<Mention> findByDocumentId(String documentId);
        List<Mention> findByEntityId(String entityId);
        List<Mention> findByProjectId(String projectId);
        void deleteByDocumentId(String documentId);
    }

    @Repository
    interface ClaimRepository extends MongoRepository<Claim, String> {
        List<Claim> findByProjectId(String projectId);
        List<Claim> findByDocumentId(String documentId);
        List<Claim> findByProjectIdAndSubjectIdAndPredicate(String projectId, String subjectId, String predicate);
        List<Claim> findByProjectIdAndSubjectId(String projectId, String subjectId);
        List<Claim> findByProjectIdAndObjectId(String projectId, String objectId);
        List<Claim> findByRunId(String runId);
        void deleteByDocumentId(String documentId);
        void deleteByDocumentIdAndLockedFalse(String documentId);
    }

    @Repository
    interface EvidenceRepository extends MongoRepository<Evidence, String> {
        List<Evidence> findByClaimId(String claimId);
        List<Evidence> findByDocumentId(String documentId);
        List<Evidence> findByProjectId(String projectId);
        void deleteByDocumentId(String documentId);
    }

    @Repository
    interface RelationshipRepository extends MongoRepository<Relationship, String> {
        List<Relationship> findByProjectId(String projectId);
        List<Relationship> findByProjectIdAndRunId(String projectId, String runId);
        void deleteByProjectId(String projectId);
        void deleteByProjectIdAndRunId(String projectId, String runId);
    }

    @Repository
    interface ConflictRepository extends MongoRepository<Conflict, String> {
        List<Conflict> findByProjectId(String projectId);
        List<Conflict> findByProjectIdAndStatus(String projectId, String status);
        void deleteByProjectIdAndStatus(String projectId, String status);
    }

    @Repository
    interface EventRepository extends MongoRepository<Event, String> {
        List<Event> findByProjectId(String projectId);
        List<Event> findByProjectIdOrderByStartTimeAsc(String projectId);
        void deleteByProjectIdAndRunId(String projectId, String runId);
    }

    @Repository
    interface FindingRepository extends MongoRepository<Finding, String> {
        List<Finding> findByProjectId(String projectId);
        List<Finding> findByProjectIdAndKind(String projectId, String kind);
        List<Finding> findByProjectIdAndHumanReviewStatus(String projectId, String humanReviewStatus);
        void deleteByProjectIdAndHumanReviewStatus(String projectId, String humanReviewStatus);
    }

    @Repository
    interface RunRepository extends MongoRepository<Run, String> {
        List<Run> findByProjectIdOrderByStartedAtDesc(String projectId);
    }

    @Repository
    interface ExtractionTraceRepository extends MongoRepository<ExtractionTrace, String> {
        List<ExtractionTrace> findByRunId(String runId);
    }

    @Repository
    interface AnalysisResultRepository extends MongoRepository<AnalysisResult, String> {
        Optional<AnalysisResult> findByProjectIdAndKindAndGraphVersion(String projectId, String kind, int graphVersion);
        List<AnalysisResult> findByProjectId(String projectId);
    }
}
