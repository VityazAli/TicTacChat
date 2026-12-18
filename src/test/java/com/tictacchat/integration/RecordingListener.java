package com.tictacchat.integration;

import com.tictacchat.client.MessageListener;
import com.tictacchat.protocol.Command;
import com.tictacchat.protocol.Message;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

public class RecordingListener implements MessageListener {

    static final long DEFAULT_TIMEOUT_MS = 3_000;

    private final BlockingQueue<Message> queue = new LinkedBlockingQueue<>();
    private final CountDownLatch lost = new CountDownLatch(1);
    private volatile String lostReason;

    @Override
    public void onMessage(Message message) {
        queue.add(message);
    }

    @Override
    public void onServerLost(String reason) {
        lostReason = reason;
        lost.countDown();
    }

    public Message await(Predicate<Message> wanted) throws InterruptedException {
        return await(wanted, DEFAULT_TIMEOUT_MS);
    }

    public Message await(Predicate<Message> wanted, long timeoutMs) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (true) {
            long left = deadline - System.nanoTime();
            Message m = left <= 0 ? null : queue.poll(left, TimeUnit.NANOSECONDS);
            if (m == null) {
                throw new AssertionError("Pesan yang ditunggu tidak datang dalam " + timeoutMs + " ms");
            }
            if (wanted.test(m)) {
                return m;
            }
        }
    }

    public Message await(Command command) throws InterruptedException {
        return await(m -> m.command() == command);
    }

    public Message awaitOk(Command forCommand) throws InterruptedException {
        return await(m -> m.command() == Command.OK && m.arg(0).equals(forCommand.name()));
    }

    public boolean awaitLost(long timeoutMs) throws InterruptedException {
        return lost.await(timeoutMs, TimeUnit.MILLISECONDS);
    }

    public String lostReason() {
        return lostReason;
    }
}
