package com.digital.evidencegraph.controller;

import com.digital.evidencegraph.model.User;
import com.digital.evidencegraph.repository.Repositories.UserRepository;
import com.digital.evidencegraph.service.AuthService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class AuthController {

    private final AuthService authService;
    private final UserRepository userRepo;

    @Data
    public static class AuthRequest {
        private String username;
        private String email;
        private String password;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthService.AuthResponse> register(@RequestBody AuthRequest req) {
        AuthService.AuthResponse resp = authService.register(req.getUsername(), req.getEmail(), req.getPassword());
        if (!resp.isSuccess()) {
            return ResponseEntity.badRequest().body(resp);
        }
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthService.AuthResponse> login(@RequestBody AuthRequest req) {
        AuthService.AuthResponse resp = authService.login(req.getUsername(), req.getPassword());
        if (!resp.isSuccess()) {
            return ResponseEntity.badRequest().body(resp);
        }
        return ResponseEntity.ok(resp);
    }

    @GetMapping("/users")
    public ResponseEntity<List<Map<String, String>>> listUsers() {
        List<Map<String, String>> users = userRepo.findAll().stream()
                .map(u -> Map.of("id", u.getId(), "username", u.getUsername(), "email", u.getEmail()))
                .toList();
        return ResponseEntity.ok(users);
    }
}
