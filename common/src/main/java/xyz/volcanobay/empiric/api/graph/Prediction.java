package xyz.volcanobay.empiric.api.graph;

import org.jetbrains.annotations.Nullable;
import xyz.volcanobay.empiric.api.thing.FieldRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

/**
 * What a client guessed about one thing's behavior graph before the server answered. It holds guessed node states and
 * guessed field values, each with a deadline. A server value that agrees with a guess ends it. A server value that
 * disagrees is ignored until the deadline, so an older sync can't undo the guess. After the deadline the server wins.
 * It does no networking and reads the clock it is given, so it can be used without a client.
 */
public final class Prediction {

    private static final long MIN_WINDOW = 250;
    private static final long MAX_WINDOW = 1500;

    /**
     * A field to put back to the value the server last told us, because the server never answered a guess.
     */
    public record Revert(FieldRef ref, Object value) {
    }

    /**
     * What {@link #expire()} found.
     */
    public record Expiry(List<Revert> reverts, boolean statesDropped) {

        public boolean any() {
            return statesDropped || !reverts.isEmpty();
        }
    }

    private static final class Guess {

        @Nullable Object value;
        @Nullable Object base;
        long deadline;
    }

    private final LongSupplier clock;
    private final IntSupplier latency;
    private final Map<String, Guess> states = new HashMap<>();
    private final Map<FieldRef, Guess> fields = new HashMap<>();

    /**
     * @param clock   Milliseconds, only compared with itself
     * @param latency Round trip time to the server in milliseconds, used to size how long a guess is held
     */
    public Prediction(LongSupplier clock, IntSupplier latency) {
        this.clock = clock;
        this.latency = latency;
    }

    public boolean isEmpty() {
        return states.isEmpty() && fields.isEmpty();
    }

    public boolean hasStates() {
        return !states.isEmpty();
    }

    public boolean hasState(String key) {
        return states.containsKey(key);
    }

    public boolean hasField(FieldRef ref) {
        return fields.containsKey(ref);
    }

    /**
     * @return The guessed state of a node if there is one, even if the guess is that it has none, otherwise {@code synced}
     */
    public @Nullable String state(String key, @Nullable String synced) {
        Guess guess = states.get(key);
        return guess == null ? synced : (String) guess.value;
    }

    /**
     * Guesses what a node now remembers.
     *
     * @param value  The new state, or null if the node forgets
     * @param extend Whether to hold the guess for a fresh time. Pass false for guesses made by ticking, so a long wait
     *               doesn't hold off the server forever.
     */
    public void guessState(String key, @Nullable String value, boolean extend) {
        hold(states, key, null, value, extend);
    }

    /**
     * Guesses what a field now holds.
     *
     * @param old    What the field held before the guess, used if the server never answers
     * @param value  The guessed value as a Boolean, Double or String
     * @param extend See {@link #guessState}
     */
    public void guessField(FieldRef ref, @Nullable Object old, Object value, boolean extend) {
        hold(fields, ref, old, value, extend);
    }

    /**
     * Takes in the node states the server sent. A guess the server agrees with ends, and so does one past its deadline.
     *
     * @return Whether any guess ended
     */
    public boolean syncedStates(Map<String, String> synced) {
        long now = clock.getAsLong();
        boolean ended = false;
        Iterator<Map.Entry<String, Guess>> each = states.entrySet().iterator();
        while (each.hasNext()) {
            Map.Entry<String, Guess> entry = each.next();
            if (Objects.equals(entry.getValue().value, synced.get(entry.getKey())) || now >= entry.getValue().deadline) {
                each.remove();
                ended = true;
            }
        }
        return ended;
    }

    /**
     * Takes in a field value the server sent.
     *
     * @return The guessed value the field should keep showing, or null if the server's value stands. When a guess ends
     * unanswered, every guessed node state ends with it.
     */
    public @Nullable Object syncedField(FieldRef ref, @Nullable Object server) {
        Guess guess = fields.get(ref);
        if (guess == null) {
            return null;
        }
        if (Objects.equals(guess.value, server)) {
            fields.remove(ref);
            return null;
        }
        if (clock.getAsLong() >= guess.deadline) {
            fields.remove(ref);
            states.clear();
            return null;
        }
        guess.base = server;
        return guess.value;
    }

    /**
     * Ends every guess that is past its deadline without an answer.
     */
    public Expiry expire() {
        long now = clock.getAsLong();
        List<Revert> reverts = new ArrayList<>();
        Iterator<Map.Entry<FieldRef, Guess>> eachField = fields.entrySet().iterator();
        while (eachField.hasNext()) {
            Map.Entry<FieldRef, Guess> entry = eachField.next();
            if (now >= entry.getValue().deadline) {
                eachField.remove();
                if (entry.getValue().base != null) {
                    reverts.add(new Revert(entry.getKey(), entry.getValue().base));
                }
            }
        }
        boolean dropped = !reverts.isEmpty() && !states.isEmpty();
        if (!reverts.isEmpty()) {
            states.clear();
        }
        Iterator<Guess> eachState = states.values().iterator();
        while (eachState.hasNext()) {
            if (now >= eachState.next().deadline) {
                eachState.remove();
                dropped = true;
            }
        }
        return new Expiry(reverts, dropped);
    }

    public void clear() {
        states.clear();
        fields.clear();
    }

    /**
     * @return The fields that have a guess, for a module to check against what it just received
     */
    public List<FieldRef> guessedFields() {
        return new ArrayList<>(fields.keySet());
    }

    private <K> void hold(Map<K, Guess> guesses, K key, @Nullable Object old, @Nullable Object value, boolean extend) {
        long now = clock.getAsLong();
        Guess guess = guesses.get(key);
        if (guess == null) {
            guess = new Guess();
            guess.base = old;
            guess.deadline = now + window();
            guesses.put(key, guess);
        } else if (extend) {
            guess.deadline = Math.max(guess.deadline, now + window());
        }
        guess.value = value;
    }

    private long window() {
        return Math.max(MIN_WINDOW, Math.min(MAX_WINDOW, latency.getAsInt() * 2L));
    }
}
