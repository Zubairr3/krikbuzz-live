package com.krikbuzz.live.auth;

import com.krikbuzz.live.auth.AuthDtos.AuthResponse;
import com.krikbuzz.live.auth.AuthDtos.LoginRequest;
import com.krikbuzz.live.auth.AuthDtos.SignupRequest;
import com.krikbuzz.live.auth.AuthDtos.UserDto;
import com.krikbuzz.live.security.JwtService;
import com.krikbuzz.live.user.Role;
import com.krikbuzz.live.user.User;
import com.krikbuzz.live.user.UserRepository;
import jakarta.validation.Valid;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;

    public AuthController(UserRepository users, PasswordEncoder encoder, JwtService jwt) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
    }

    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(@Valid @RequestBody SignupRequest req) {
        String email = normalize(req.email());
        if (users.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        // Role is never read from the request: every public signup is a FAN.
        User user = new User(email, encoder.encode(req.password()), req.name().trim(), Role.FAN);
        try {
            user = users.save(user);
        } catch (DataIntegrityViolationException e) {
            // Two signups for the same email racing past the check above.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new AuthResponse(jwt.issue(user), UserDto.from(user)));
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest req) {
        // Same message for unknown email and wrong password so accounts can't be probed.
        User user = users.findByEmail(normalize(req.email()))
                .filter(u -> encoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));
        return new AuthResponse(jwt.issue(user), UserDto.from(user));
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
