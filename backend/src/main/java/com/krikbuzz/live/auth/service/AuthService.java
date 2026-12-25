package com.krikbuzz.live.auth.service;

import com.krikbuzz.live.auth.dto.AuthDtos.AuthResponse;
import com.krikbuzz.live.auth.dto.AuthDtos.LoginRequest;
import com.krikbuzz.live.auth.dto.AuthDtos.SignupRequest;
import com.krikbuzz.live.auth.dto.AuthDtos.UserDto;
import com.krikbuzz.live.security.JwtService;
import com.krikbuzz.live.user.entity.Role;
import com.krikbuzz.live.user.entity.User;
import com.krikbuzz.live.user.repository.UserRepository;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
    }

    public AuthResponse signup(SignupRequest request) {
        String email = normalize(request.email());
        if (users.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        User user = new User(email, encoder.encode(request.password()), request.name().trim(), Role.FAN);
        try {
            user = users.save(user);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        return new AuthResponse(jwt.issue(user), UserDto.from(user));
    }

    public AuthResponse login(LoginRequest request) {
        User user = users.findByEmail(normalize(request.email()))
                .filter(candidate -> encoder.matches(request.password(), candidate.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Invalid email or password"));
        return new AuthResponse(jwt.issue(user), UserDto.from(user));
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
