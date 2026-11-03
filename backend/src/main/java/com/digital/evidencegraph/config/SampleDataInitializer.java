package com.digital.evidencegraph.config;

import com.digital.evidencegraph.dbms.service.SqlMirrorService;
import com.digital.evidencegraph.model.Project;
import com.digital.evidencegraph.model.User;
import com.digital.evidencegraph.repository.Repositories.ProjectRepository;
import com.digital.evidencegraph.repository.Repositories.UserRepository;
import com.digital.evidencegraph.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Initializes default user accounts and an empty research project for instant testing.
 * No synthetic or fake documents are seeded—all data entities will come from real user uploads
 * processed through the Python extraction service and Ollama local LLM!
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SampleDataInitializer implements CommandLineRunner {

    private final UserRepository userRepo;
    private final ProjectRepository projectRepo;
    private final AuthService authService;
    private final SqlMirrorService sqlMirrorService;

    @Override
    public void run(String... args) {
        // 1. Ensure default users exist
        User defaultUser = userRepo.findByUsernameIgnoreCase("admin").orElse(null);
        if (defaultUser == null) {
            AuthService.AuthResponse resp = authService.register("admin", "admin@evidencegraph.local", "password123");
            defaultUser = userRepo.findById(resp.getUserId()).orElse(null);
            log.info("Initialized default user: 'admin' (password: password123)");
        }

        if (userRepo.findByUsernameIgnoreCase("asha").isEmpty()) {
            authService.register("asha", "asha@evidencegraph.local", "password123");
            log.info("Initialized user account: 'asha' (password: password123)");
        }

        // 2. Ensure default research project exists if no projects exist
        if (projectRepo.count() == 0 && defaultUser != null) {
            Project initialProject = Project.builder()
                    .userId(defaultUser.getId())
                    .name("Verity Investigation")
                    .description("Forensic investigation project ready for document upload, LLM extraction, and evidence graph analysis.")
                    .tags(List.of("investigation", "evidence-graph"))
                    .status("ACTIVE")
                    .graphVersion(1)
                    .dirty(false)
                    .createdAt(Instant.now())
                    .updatedAt(Instant.now())
                    .build();

            Project saved = projectRepo.save(initialProject);
            sqlMirrorService.syncProject(saved);

            // Sync into User's hierarchical document in MongoDB
            authService.syncUserProjectDataEntities(
                    defaultUser.getId(),
                    saved.getId(),
                    saved.getName(),
                    saved.getDescription(),
                    1
            );
            log.info("Initialized clean research project 'Verity Investigation' for user 'admin' (Zero synthetic data).");
        }
    }
}
