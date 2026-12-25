package com.krikbuzz.live.chat.service;

/**
 * Decides whether a fan may send another chat message right now. It is an interface so that the
 * in-memory version used on one server can be swapped for a shared (Redis) one when the app runs on
 * several instances.
 */
public interface ChatRateLimiter {

    /**
     * Counts one message for this fan if the limit allows it.
     *
     * @return true if the message may go ahead; false if the fan is over the limit (nothing is counted)
     */
    boolean tryAcquire(long userId);
}