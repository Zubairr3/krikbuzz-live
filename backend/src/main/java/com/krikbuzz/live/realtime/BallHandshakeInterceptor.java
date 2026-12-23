package com.krikbuzz.live.realtime;

import com.krikbuzz.live.match.repository.MatchRepository;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

/**
 * Checks {@code /ws?matchId=<id>&since=<seq>} before the connection is upgraded, so a bad request gets a
 * clear HTTP error instead of a socket that opens and immediately closes.
 *
 * <ul>
 *   <li>missing {@code matchId}, or {@code since} that is not a whole number of 0 or more: 400</li>
 *   <li>unknown match: 404</li>
 * </ul>
 * {@code since} is optional. Leaving it out means "live balls only"; {@code since=0} means "from the
 * very first ball".
 */
@Component
public class BallHandshakeInterceptor implements HandshakeInterceptor {

    static final String MATCH_ID = "matchId";
    static final String SINCE = "since";

    private final MatchRepository matches;

    public BallHandshakeInterceptor(MatchRepository matches) {
        this.matches = matches;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler handler, Map<String, Object> attributes) {
        MultiValueMap<String, String> params = UriComponentsBuilder.fromUri(request.getURI())
                .build().getQueryParams();

        String matchId = decode(params.getFirst(MATCH_ID));
        if (matchId == null || matchId.isBlank()) {
            return reject(response, HttpStatus.BAD_REQUEST);
        }

        String rawSince = decode(params.getFirst(SINCE));
        if (rawSince != null && !rawSince.isBlank()) {
            long since;
            try {
                since = Long.parseLong(rawSince.trim());
            } catch (NumberFormatException e) {
                return reject(response, HttpStatus.BAD_REQUEST);
            }
            if (since < 0) {
                return reject(response, HttpStatus.BAD_REQUEST);
            }
            attributes.put(SINCE, since);
        }

        if (!matches.existsById(matchId)) {
            return reject(response, HttpStatus.NOT_FOUND);
        }
        attributes.put(MATCH_ID, matchId);
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler handler, Exception exception) {
        // nothing to do
    }

    private static boolean reject(ServerHttpResponse response, HttpStatus status) {
        response.setStatusCode(status);
        return false;
    }

    private static String decode(String value) {
        return value == null ? null : UriUtils.decode(value, StandardCharsets.UTF_8);
    }
}