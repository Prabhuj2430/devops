package com.store.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private TokenService tokenService;

    @InjectMocks
    private AuthService authService;

    @Test
    void registrationNormalizesEmailHashesPasswordAndIssuesToken() {
        when(tokenService.issue("buyer@example.test")).thenReturn("signed-token");

        AuthService.AuthResponse response = authService.register(" Buyer@Example.Test ", "password123");

        ArgumentCaptor<String> passwordHash = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).update(anyString(), eq("buyer@example.test"), passwordHash.capture());
        assertTrue(new BCryptPasswordEncoder().matches("password123", passwordHash.getValue()));
        assertEquals(new AuthService.AuthResponse("signed-token", "buyer@example.test"), response);
    }

    @Test
    void duplicateRegistrationReturnsConflict() {
        doThrow(new DataIntegrityViolationException("duplicate"))
                .when(jdbcTemplate).update(anyString(), any(Object[].class));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> authService.register("buyer@example.test", "password123"));

        assertEquals(409, error.getStatusCode().value());
    }

    @Test
    void loginNormalizesEmailAndIssuesTokenForValidPassword() {
        String passwordHash = new BCryptPasswordEncoder().encode("password123");
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq("buyer@example.test")))
                .thenReturn(List.of(passwordHash));
        when(tokenService.issue("buyer@example.test")).thenReturn("signed-token");

        AuthService.AuthResponse response = authService.login("Buyer@Example.Test", "password123");

        assertEquals(new AuthService.AuthResponse("signed-token", "buyer@example.test"), response);
    }

    @Test
    void loginRejectsUnknownEmailAndWrongPassword() {
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
        ResponseStatusException missingEmail = assertThrows(ResponseStatusException.class,
                () -> authService.login("buyer@example.test", "password123"));
        assertEquals(401, missingEmail.getStatusCode().value());

        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq("buyer@example.test")))
                .thenReturn(List.of(new BCryptPasswordEncoder().encode("different-password")));
        ResponseStatusException wrongPassword = assertThrows(ResponseStatusException.class,
                () -> authService.login("buyer@example.test", "password123"));
        assertEquals(401, wrongPassword.getStatusCode().value());
    }
}
