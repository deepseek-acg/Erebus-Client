package dev.erebus.client.input;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The ordered core of {@link InboundGate}: one first-in, first-out queue of incoming tasks shared by every owner that
 * holds them, plus each owner's hold and its deadline. While any hold is active, every arriving task joins the back of
 * the queue; once the last hold ends, the queue is replayed from the front before anything newer runs. A task can
 * never overtake an older one, whichever module held it.
 *
 * <p>A hold can start on a task (KnockbackDelay starts on the velocity packet of the target you just hit): the
 * {@code starter} is asked about a task that nothing holds, and when it starts a hold the task is the first one
 * queued. This also works while the queue is being replayed: a replayed task that starts a hold goes back to the
 * front of the queue, and the replay stops there. A task that started a hold runs when it is replayed; it is not asked to start one again.
 *
 * <p>Pure logic with no game types, so it can be tested; the caller supplies time and the replay. Not thread-safe:
 * the game thread only.
 */
public final class InboundHolds<T> {
    private final ArrayDeque<T> queue = new ArrayDeque<>();
    private final Map<Object, Long> holds = new LinkedHashMap<>();
    /** Queued tasks that started a hold; replayed, they run instead of starting the same hold again. */
    private final Set<T> triggers = Collections.newSetFromMap(new IdentityHashMap<>());
    private final int cap;
    private boolean replaying;
    private T replayingTask;
    /** Whether a client tick is running: what is let go of now waits for the start of the next one. */
    private boolean inTick;
    /** How many tasks at the front of the queue were let go of during the tick and run at the next one's start. */
    private int due;

    /** @param cap queue length at which every hold ends and the queue is replayed, so it cannot grow without bound */
    public InboundHolds(int cap) {
        this.cap = Math.max(1, cap);
    }

    /** Whether any owner holds. */
    public boolean holding() {
        return !holds.isEmpty();
    }

    /** Whether {@code owner} holds. */
    public boolean holding(Object owner) {
        return holds.containsKey(owner);
    }

    /** Tasks waiting in the queue. */
    public int size() {
        return queue.size();
    }

    /** Whether the queue is being replayed right now. */
    public boolean replaying() {
        return replaying;
    }

    /** Holds for {@code owner} until {@code deadlineNanos}; calling it again moves the deadline. */
    public void hold(Object owner, long deadlineNanos) {
        if (owner != null) holds.put(owner, deadlineNanos);
    }

    /** The deadline of {@code owner}'s hold, or {@link Long#MIN_VALUE} when it holds nothing. */
    public long deadline(Object owner) {
        Long d = holds.get(owner);
        return d == null ? Long.MIN_VALUE : d;
    }

    /** Ends {@code owner}'s hold. Returns whether it had one. The caller replays with {@link #drain}. */
    public boolean release(Object owner) {
        return owner != null && holds.remove(owner) != null;
    }

    /** Ends every hold. The caller replays with {@link #drain}. */
    public void releaseAll() {
        holds.clear();
    }

    /** Ends every hold whose deadline has passed. Returns whether any ended. */
    public boolean expire(long nowNanos) {
        boolean changed = false;
        Iterator<Map.Entry<Object, Long>> it = holds.entrySet().iterator();
        while (it.hasNext()) {
            if (nowNanos - it.next().getValue() >= 0) {
                it.remove();
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Decides what happens to a task arriving at its handler. Returns true when the task was queued and its handler
     * must not run now.
     *
     * @param starter asked about a task nothing holds; it may call {@link #hold} and return true to hold from it
     * @param replay  runs one queued task through its handler again (which calls this method once more)
     */
    public boolean offer(T task, long nowNanos, Predicate<T> starter, Consumer<T> replay) {
        if (task == null) return false;
        if (replaying) {
            // A queued task on its way through again. It runs unless it starts a new hold, in which case it is the
            // first task of that hold and the replay stops here.
            if (task != replayingTask) return false;
            if (triggers.remove(task)) return false;
            if (starter.test(task) && holding()) {
                triggers.add(task);
                queue.addFirst(task);
                return true;
            }
            return false;
        }
        expire(nowNanos);
        if (!holding() && !queue.isEmpty()) drain(replay);
        if (holding() || !queue.isEmpty()) {
            queue.addLast(task);
            if (queue.size() >= cap) {
                holds.clear();
                drain(replay);
            }
            return true;
        }
        if (starter.test(task) && holding()) {
            triggers.add(task);
            queue.addLast(task);
            return true;
        }
        return false;
    }

    /**
     * The start of a client tick, before anything in it sends a packet: runs what the last tick let go of, then what
     * nothing holds any more.
     */
    public void beginTick(long nowNanos, Consumer<T> replay) {
        inTick = false;
        if (replaying) return;
        expire(nowNanos);
        drain(replay);
        inTick = true;
    }

    /** The end of a client tick, after its last packet. */
    public void endTick() {
        inTick = false;
    }

    /** Whether a client tick is running. */
    public boolean inTick() {
        return inTick;
    }

    /**
     * Replays what nothing holds any more: at once between ticks, at the start of the next tick during one. The game
     * answers the server's latency probes between ticks, never after an attack or a use in the same tick, and Grim
     * flags an answer that comes there (Post, and PacketOrderB when it lands between an attack and its swing).
     */
    public void settle(Consumer<T> replay) {
        if (holding()) return;
        if (inTick) due = queue.size();
        else drain(replay);
    }

    /**
     * Replays the queue in order while nothing holds, and what the last tick let go of even if something does. A
     * replayed task that starts a hold stops the replay.
     */
    public void drain(Consumer<T> replay) {
        if (replaying) return;
        replaying = true;
        try {
            T t;
            while ((due > 0 || !holding()) && (t = queue.pollFirst()) != null) {
                if (due > 0) due--;
                replayingTask = t;
                replay.accept(t);
                if (queue.peekFirst() == t) due = 0; // it started a hold of its own: the rest waits behind it
            }
        } finally {
            replaying = false;
            replayingTask = null;
        }
    }

    /**
     * Runs the task at the front of the queue now, ahead of the rest and while every hold stays on, when it is a task
     * that started a hold. Order is kept: it was the oldest task waiting. Returns whether it ran.
     */
    public boolean replayFrontTrigger(Consumer<T> replay) {
        if (replaying) return false;
        T front = queue.peekFirst();
        if (front == null || !triggers.contains(front)) return false;
        queue.pollFirst();
        if (due > 0) due--;
        replaying = true;
        replayingTask = front;
        try {
            replay.accept(front);
        } finally {
            replaying = false;
            replayingTask = null;
        }
        return true;
    }

    /** Drops every hold and queued task without replaying anything. */
    public void clear() {
        holds.clear();
        queue.clear();
        triggers.clear();
        due = 0;
    }
}
