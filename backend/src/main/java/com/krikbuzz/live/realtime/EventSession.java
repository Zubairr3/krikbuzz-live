package com.krikbuzz.live.realtime;

import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * One fan connected to {@code /ws/events}. It owns a bounded queue of ready-made JSON frames and one
 * sender thread; that thread is the only code that ever writes to the socket (a WebSocket session
 * does not allow two writers at once).
 *
 * <p>Unlike the ball feed there is no replay here: events are pushed live only. A fan who reconnects
 * catches up through the normal HTTP endpoints (for chat, {@code GET /api/matches/{id}/chat?since=<id>}).
 */
final class EventSession implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(EventSession.class);

    private final WebSocketSession ws;
    private final String matchId;
    private final BlockingQueue<String> queue;
    private final long pingSeconds;

    private volatile boolean stopped;
    private volatile boolean overloaded;
    private volatile Thread worker;

    EventSession(WebSocketSession ws, String matchId, int queueCapacity, long pingSeconds) {
        this.ws = ws;
        this.matchId = matchId;
        this.queue = new ArrayBlockingQueue<>(queueCapacity);
        this.pingSeconds = pingSeconds;
    }

    String matchId() {
        return matchId;
    }

    /** Called by the hub for every event. Never blocks. Returns false if this fan's queue is full. */
    boolean offer(String frame) {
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
            while (isLive()) {
                String frame = queue.poll(pingSeconds, TimeUnit.SECONDS);
                if (frame == null) {
                    ws.sendMessage(new PingMessage()); // keeps idle connections open through proxies
                } else {
                    ws.sendMessage(new TextMessage(frame));
                }
            }
        } catch (InterruptedException e) {
            // stop() or overload() woke us; fall through to close
        } catch (IOException e) {
            log.debug("Event socket {} ended: {}", ws.getId(), e.toString());
        } catch (RuntimeException e) {
            log.debug("Event socket {} failed: {}", ws.getId(), e.toString());
        } finally {
            closeQuietly();
        }
    }

    private void closeQuietly() {
        try {
            if (ws.isOpen()) {
                ws.close(overloaded
                        ? CloseStatus.SERVICE_OVERLOAD.withReason("Too slow: reconnect")
                        : CloseStatus.NORMAL);
            }
        } catch (Exception ignored) {
            // already closed or half-closed; nothing more to do
        }
    }
}