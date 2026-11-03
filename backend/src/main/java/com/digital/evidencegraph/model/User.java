package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * MongoDB Hierarchical Schema:
 * Database: digital-evidence-graph
 *   └── UserName (User Document)
 *       └── Research Projects (List<UserResearchProject>)
 *           └── Data Entities (DataEntitiesContainer)
 *               ├── chunks
 *               ├── claims
 *               ├── conflicts
 *               ├── documents
 *               ├── entities
 *               ├── relationships
 *               └── runs
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "users")
public class User {

    @Id
    private String id;

    @Indexed(unique = true)
    private String username; // The UserName

    @Indexed(unique = true)
    private String email;

    private String passwordHash;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    private Instant lastLoginAt;

    @Builder.Default
    private List<UserResearchProject> researchProjects = new ArrayList<>();

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserResearchProject {
        private String projectId;
        private String projectName;
        private String description;
        @Builder.Default
        private String status = "ACTIVE";
        @Builder.Default
        private int graphVersion = 1;
        private Instant createdAt;
        private Instant updatedAt;

        @Builder.Default
        private DataEntitiesContainer dataEntities = new DataEntitiesContainer();
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DataEntitiesContainer {
        @Builder.Default
        private List<DocumentMetadata> documents = new ArrayList<>();
        @Builder.Default
        private List<Entity> entities = new ArrayList<>();
        @Builder.Default
        private List<Claim> claims = new ArrayList<>();
        @Builder.Default
        private List<Relationship> relationships = new ArrayList<>();
        @Builder.Default
        private List<Conflict> conflicts = new ArrayList<>();
        @Builder.Default
        private List<Chunk> chunks = new ArrayList<>();
        @Builder.Default
        private List<Run> runs = new ArrayList<>();
    }
}
