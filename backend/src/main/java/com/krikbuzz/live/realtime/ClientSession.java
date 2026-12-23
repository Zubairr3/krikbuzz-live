package com.krikbuzz.live.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.service.BallService;
import com.krikbuzz.live.match.dto.MatchDtos.BallDto;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;


import com.krikbuzz.live.match.dto.MatchDtos;
/**
 * One connected fan. It owns a bounded queue of live balls and one sender thread, and that thread is the
 * only code that ever writes to the socket.
 *
 * <p>How a fan stays in step with the match, in three parts:
 * <ol>
 *   <li><b>Replay.</b> If the fan connected with {@code since=N}, the thread first sends every stored ball
 *       after N from the database, oldest first, in pages of {@link #PAGE_SIZE}.</li>
 *   <li><b>Live.</b> Then it sends balls from its queue as the hub hands them over.</li>
 *   <li><b>Hand-off safety.</b> The hub registers this session (so its queue starts filling) BEFORE the
 *       replay reads the database. So a ball is either already stored when the replay reads, or it
 *       arrives in the queue afterwards, and possibly both. The sender remembers the last seq it sent,
 *       skips anything at or below it, and if a frame ever jumps ahead it fills the hole from the database
 *       first. Result: no ball is lost, none is repeated, and all arrive in seq order.</li>
 * </ol>
 *
 * <p>A fan that cannot keep up (queue full) is closed with status 1013 rather than slowing anyone else
 * down. It reconnects with the last seq it saw and replays what it missed.
 */
final class ClientSession implements Runnable {

    /** {@code startAfter} meaning "no replay: send only balls published from now on". */
    static final long LIVE_ONLY = -1;

    /** Stored balls are replayed this many at a time so a long replay never loads everything at once. */
    static final int PAGE_SIZE = 500;

    private static final Logger log = LoggerFactory.getLogger(ClientSession.class);

    /** A ball already turned into its JSON text, shared by every fan so it is serialized once. */
    record Frame(long seq, String json) {
    }

    private final WebSocketSession ws;
    private final String matchId;
    private final long startAfter;
    private final BallService ballService;
    private final ObjectMapper json;
    private final BlockingQueue<Frame> queue;
    private final long pingSeconds;

    private volatile boolean stopped;
    private volatile boolean overloaded;
    private volatile Thread worker;

    ClientSession(WebSocketSession ws, String matchId, long startAfter, BallService ballService,
                  ObjectMapper json, int queueCapacity, long pingSeconds) {
        this.ws = ws;
        this.matchId = matchId;
        this.startAfter = startAfter;
        this.ballService = ballService;
        this.json = json;
        this.queue = new ArrayBlockingQueue<>(queueCapacity);
        this.pingSeconds = pingSeconds;
    }

    String matchId() {
        return matchId;
    }

    /** Called by the hub for every new ball. Never blocks. Returns false if this fan's queue is full. */
    boolean offer(Frame frame) {
        return queue.offer(frame);
    }

    /** This fan is too slow: close it (the sender thread does the closing) and let it reconnect. */
    void overload() {
        overloaded = true;
        wake();
    }

    /** The connection is gone: end the sender thread. */
    void stop() {
        stopped = true;
        wake();
    }

    private void wake() {
        Thread t = worker;
        if (t != null) {
            t.interrupt();
        }
    }

    private boolean isLive() {
        return !stopped && !overloaded && ws.isOpen();
    }

    @Override
    public void run() {
        worker = Thread.currentThread();
        try {
            long last = startAfter == LIVE_ONLY ? LIVE_ONLY : catchUp(startAfter, Long.MAX_VALUE);
            live(last);
        } catch (InterruptedException e) {
            // stop() or overload() woke us; fall through to close
        } catch (Exception e) {
            log.debug("WebSocket session {} ended: {}", ws.getId(), e.toString());
        } finally {
            closeQuietly();
        }
    }

    /**
     * Sends stored balls after {@code last}, oldest first, until none are left or {@code upTo} has been
     * sent. Returns the seq of the last ball sent (or {@code last} if nothing was).
     */
    private long catchUp(long last, long upTo) throws IOException, InterruptedException {
        while (isLive() && last < upTo) {
            List<Ball> page = ballService.page(matchId, last, PAGE_SIZE);
            if (page.isEmpty()) {
                break;
            }
            for (Ball ball : page) {
                if (!isLive()) {
                    return last;
                }
                ws.sendMessage(new TextMessage(json.writeValueAsString(BallDto.from(ball))));
                last = ball.getSeq();
                if (last >= upTo) {
                    break;
                }
            }
        }
        return last;
    }

    private void live(long last) throws IOException, InterruptedException {
        while (isLive()) {
            Frame frame = queue.poll(pingSeconds, TimeUnit.SECONDS);
            if (frame == null) {
                ws.sendMessage(new PingMessage()); // keeps idle connections open through proxies
                continue;
            }
            if (last != LIVE_ONLY) {
                if (frame.seq() <= last) {
                    continue; // already sent during the replay
                }
                if (frame.seq() > last + 1) {
                    last = catchUp(last, frame.seq()); // a hole: fill it from the database first
                    if (frame.seq() <= last) {
                        continue; // the fill already included this very ball
                    }
                }
            }
            ws.sendMessage(new TextMessage(frame.json()));
            last = frame.seq();
        }
    }

    private void closeQuietly() {
        try {
            if (ws.isOpen()) {
                ws.close(overloaded
                        ? CloseStatus.SERVICE_OVERLOAD.withReason("Too slow: reconnect with your last seq")
                        : CloseStatus.NORMAL);
            }
        } catch (Exception ignored) {
            // already closed or half-closed; nothing more to do
        }
    }
}
