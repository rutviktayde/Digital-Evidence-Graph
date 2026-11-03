package com.digital.evidencegraph.service;

import com.digital.evidencegraph.model.User;
import com.digital.evidencegraph.model.User.*;
import com.digital.evidencegraph.repository.Repositories.*;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepo;
    private final DocumentRepository docRepo;
    private final EntityRepository entityRepo;
    private final ClaimRepository claimRepo;
    private final RelationshipRepository relRepo;
    private final ConflictRepository conflictRepo;
    private final ChunkRepository chunkRepo;
    private final RunRepository runRepo;

    @Data
    @Builder
    public static class AuthResponse {
        private boolean success;
        private String message;
        private String userId;
        private String username;
        private String email;
        private String token;
    }

    public AuthResponse register(String username, String email, String password) {
        if (username == null || username.trim().isEmpty()) {
            return AuthResponse.builder().success(false).message("Username is required").build();
        }
        if (password == null || password.length() < 4) {
            return AuthResponse.builder().success(false).message("Password must be at least 4 characters").build();
        }
        String cleanUsername = username.trim();
        String cleanEmail = (email != null && !email.trim().isEmpty()) ? email.trim() : cleanUsername.toLowerCase() + "@evidencegraph.local";

        if (userRepo.existsByUsernameIgnoreCase(cleanUsername)) {
            return AuthResponse.builder().success(false).message("Username '" + cleanUsername + "' is already taken").build();
        }

        String hash = hashPassword(password);
        User user = User.builder()
                .username(cleanUsername)
                .email(cleanEmail)
                .passwordHash(hash)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .lastLoginAt(Instant.now())
                .researchProjects(new ArrayList<>())
                .build();

        User saved = userRepo.save(user);
        log.info("Registered new user: {} (ID: {})", saved.getUsername(), saved.getId());

        return AuthResponse.builder()
                .success(true)
                .message("User registered successfully")
                .userId(saved.getId())
                .username(saved.getUsername())
                .email(saved.getEmail())
                .token(UUID.randomUUID().toString())
                .build();
    }

    public AuthResponse login(String identifier, String password) {
        if (identifier == null || password == null) {
            return AuthResponse.builder().success(false).message("Credentials required").build();
        }
        String cleanId = identifier.trim();
        Optional<User> userOpt = userRepo.findByUsernameIgnoreCase(cleanId);
        if (userOpt.isEmpty()) {
            userOpt = userRepo.findByEmailIgnoreCase(cleanId);
        }

        if (userOpt.isEmpty()) {
            return AuthResponse.builder().success(false).message("Invalid username or password").build();
        }

        User user = userOpt.get();
        if (!verifyPassword(password, user.getPasswordHash())) {
            return AuthResponse.builder().success(false).message("Invalid username or password").build();
        }

        user.setLastLoginAt(Instant.now());
        userRepo.save(user);
        log.info("User logged in: {}", user.getUsername());

        return AuthResponse.builder()
                .success(true)
                .message("Login successful")
                .userId(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .token(UUID.randomUUID().toString())
                .build();
    }

    /**
     * Synchronizes a project's data entities into the user's hierarchical document in MongoDB
     * so MongoDB Compass shows:
     * Database: digital-evidence-graph
     *   └── UserName
     *       └── Research Projects
     *           └── Data Entities (chunks, claims, conflicts, documents, entities, relationships, runs)
     */
    public void syncUserProjectDataEntities(String userId, String projectId, String projectName, String desc, int graphVersion) {
        if (userId == null) return;
        userRepo.findById(userId).ifPresent(user -> {
            UserResearchProject projectEntry = null;
            for (UserResearchProject p : user.getResearchProjects()) {
                if (projectId.equals(p.getProjectId())) {
                    projectEntry = p;
                    break;
                }
            }

            if (projectEntry == null) {
                projectEntry = UserResearchProject.builder()
                        .projectId(projectId)
                        .projectName(projectName)
                        .description(desc)
                        .status("ACTIVE")
                        .graphVersion(graphVersion)
                        .createdAt(Instant.now())
                        .updatedAt(Instant.now())
                        .dataEntities(new DataEntitiesContainer())
                        .build();
                user.getResearchProjects().add(projectEntry);
            } else {
                projectEntry.setProjectName(projectName);
                projectEntry.setGraphVersion(graphVersion);
                projectEntry.setUpdatedAt(Instant.now());
            }

            // Populate all data entities for this project
            DataEntitiesContainer de = projectEntry.getDataEntities();
            de.setDocuments(docRepo.findByProjectIdAndDeletedAtIsNull(projectId));
            de.setEntities(entityRepo.findByProjectId(projectId));
            de.setClaims(claimRepo.findByProjectId(projectId));
            de.setRelationships(relRepo.findByProjectId(projectId));
            de.setConflicts(conflictRepo.findByProjectId(projectId));
            de.setChunks(chunkRepo.findByProjectId(projectId));
            de.setRuns(runRepo.findByProjectIdOrderByStartedAtDesc(projectId));

            user.setUpdatedAt(Instant.now());
            userRepo.save(user);
            log.info("Synced hierarchical DataEntities to MongoDB user '{}' for project '{}'", user.getUsername(), projectId);
        });
    }

    private String hashPassword(String password) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(("salt_deg_" + password).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return password;
        }
    }

    private boolean verifyPassword(String rawPassword, String storedHash) {
        if (storedHash == null) return false;
        return hashPassword(rawPassword).equals(storedHash);
    }
}
