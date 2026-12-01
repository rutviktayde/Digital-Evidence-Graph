package com.digital.evidencegraph.service;

import com.digital.evidencegraph.model.Chunk;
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

    private static final int MAX_EMBEDDED_RECORDS = 200;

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
     * Synchronizes a bounded project summary into the user's hierarchical document
     * in MongoDB without risking MongoDB's 16 MB BSON document size limit on large corpora.
     */
    public void syncUserProjectDataEntities(String userId, String projectId, String projectName, String desc, int graphVersion) {
        if (userId == null) return;
        try {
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

                DataEntitiesContainer de = projectEntry.getDataEntities();
                de.setDocuments(capList(docRepo.findByProjectIdAndDeletedAtIsNull(projectId), MAX_EMBEDDED_RECORDS));
                de.setEntities(capList(entityRepo.findByProjectId(projectId), MAX_EMBEDDED_RECORDS));
                de.setClaims(capList(claimRepo.findByProjectId(projectId), MAX_EMBEDDED_RECORDS));
                de.setRelationships(capList(relRepo.findByProjectId(projectId), MAX_EMBEDDED_RECORDS));
                de.setConflicts(capList(conflictRepo.findByProjectId(projectId), MAX_EMBEDDED_RECORDS));
                // Omit full chunk text inside the embedded User document to stay well under 16 MB BSON limit;
                // full chunks are stored in the flat `chunks` collection.
                List<Chunk> chunks = chunkRepo.findByProjectId(projectId);
                List<Chunk> lightweightChunks = new ArrayList<>();
                for (int i = 0; i < Math.min(chunks.size(), 50); i++) {
                    Chunk c = chunks.get(i);
                    String txt = c.getText();
                    lightweightChunks.add(Chunk.builder()
                            .id(c.getId())
                            .projectId(c.getProjectId())
                            .documentId(c.getDocumentId())
                            .seq(c.getSeq())
                            .kind(c.getKind())
                            .charCount(c.getCharCount())
                            .text(txt != null && txt.length() > 200 ? txt.substring(0, 200) + "..." : txt)
                            .location(c.getLocation())
                            .build());
                }
                de.setChunks(lightweightChunks);
                de.setRuns(capList(runRepo.findByProjectIdOrderByStartedAtDesc(projectId), 50));

                user.setUpdatedAt(Instant.now());
                userRepo.save(user);
                log.info("Synced hierarchical DataEntities to MongoDB user '{}' for project '{}'", user.getUsername(), projectId);
            });
        } catch (Exception ex) {
            log.warn("Skipped hierarchical User document sync for project {} (non-fatal): {}", projectId, ex.getMessage());
        }
    }

    private <T> List<T> capList(List<T> items, int limit) {
        if (items == null) return new ArrayList<>();
        if (items.size() <= limit) return items;
        return new ArrayList<>(items.subList(0, limit));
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
