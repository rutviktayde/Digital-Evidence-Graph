package com.digital.evidencegraph.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "projects")
public class Project {

    @Id
    private String id;

    private String userId;

    private String name;

    private String description;

    @Builder.Default
    private List<String> tags = new ArrayList<>();

    @Builder.Default
    private String status = "ACTIVE"; // ACTIVE | PROCESSING | ARCHIVED

    @Builder.Default
    private Integer graphVersion = 1;

    @Builder.Default
    private Boolean dirty = false;

    @Builder.Default
    private ProjectStats stats = new ProjectStats();

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    private Instant deletedAt;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProjectStats {
        @Builder.Default
        private int documents = 0;
        @Builder.Default
        private int entities = 0;
        @Builder.Default
        private int claims = 0;
        @Builder.Default
        private int conflicts = 0;
        @Builder.Default
        private int events = 0;
        @Builder.Default
        private int findings = 0;
    }
}
