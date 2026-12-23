package com.krikbuzz.live.auth.controller;

import com.krikbuzz.live.auth.dto.AuthDtos.AuthResponse;
import com.krikbuzz.live.auth.dto.AuthDtos.LoginRequest;
import com.krikbuzz.live.auth.dto.AuthDtos.SignupRequest;
import com.krikbuzz.live.auth.dto.AuthDtos.UserDto;
import com.krikbuzz.live.auth.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(@Valid @RequestBody SignupRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(authService.signup(req));
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req) {
        return authService.login(req);
    }
}
