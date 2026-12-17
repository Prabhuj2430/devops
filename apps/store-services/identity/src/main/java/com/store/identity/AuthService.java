package com.store.identity;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {
    private final JdbcTemplate jdbcTemplate;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final TokenService tokenService;

    public AuthService(JdbcTemplate jdbcTemplate, TokenService tokenService) {
        this.jdbcTemplate = jdbcTemplate;
        this.tokenService = tokenService;
    }

    public AuthResponse register(String email, String password) {
        String normalizedEmail = normalize(email);
        try {
            jdbcTemplate.update("INSERT INTO identity.users (email, password_hash) VALUES (?, ?)",
                    normalizedEmail, passwordEncoder.encode(password));
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        return new AuthResponse(tokenService.issue(normalizedEmail), normalizedEmail);
    }

    public AuthResponse login(String email, String password) {
        String normalizedEmail = normalize(email);
        var users = jdbcTemplate.query(
                "SELECT password_hash FROM identity.users WHERE email = ?",
                (result, row) -> result.getString("password_hash"),
                normalizedEmail);
        if (users.isEmpty() || !passwordEncoder.matches(password, users.getFirst())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        return new AuthResponse(tokenService.issue(normalizedEmail), normalizedEmail);
    }

    private String normalize(String email) {
        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }

    public record AuthResponse(String token, String email) {
    }
}
