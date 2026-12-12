/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.preference;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

import kiss.I;
import kiss.Signal;
import kiss.Storable;
import kiss.Variable;
import kiss.WiseFunction;

/**
 * A typed, observable settings object persisted as one JSON file per class, following Viewtify's
 * {@code Preferences} design. A subclass declares {@link #initialize(Object) initialized} fields;
 * each field is a {@link Variable} whose changes are saved automatically and can be observed by the
 * UI. Unlike {@code java.util.prefs}, a new default only has to be changed in one place: a value
 * which was never stored stays equal to that default.
 */
public abstract class Preferences implements Storable<Preferences> {

    /** One instance per settings class, restored from disk on first access. */
    private static final Map<Class<? extends Preferences>, Preferences> CACHE = new ConcurrentHashMap<>();

    /** The directory holding the JSON files, relative to the working directory unless overridden. */
    private static final String DIRECTORY = ".prefs";

    /** English caption and explanation of this page, used when a settings panel is generated. */
    private String title;

    private String description;

    /** Sets the page caption shown above the generated rows. */
    protected final void title(String source) {
        title = source;
    }

    /** Sets the page explanation shown under the caption. */
    protected final void description(String source) {
        description = source;
    }

    /** The untranslated page caption, defaulting to the class name. */
    public String title() {
        return title == null ? getClass().getSimpleName() : title;
    }

    /** The untranslated page explanation; empty when none was declared. */
    public String description() {
        return description == null ? "" : description;
    }

    /** Creates a preference with a default value. */
    protected final <V> Preference<V> initialize(V defaultValue) {
        return new Preference<>(defaultValue);
    }

    /** Creates a comparable preference with a default value. */
    protected final <C extends Comparable<? super C>> ComparablePreference<C> initialize(C defaultValue) {
        return new ComparablePreference<>(defaultValue);
    }

    /** Creates an integer preference with a default value. */
    protected final IntPreference initialize(int defaultValue) {
        return new IntPreference(defaultValue);
    }

    /** Creates a long preference with a default value. */
    protected final LongPreference initialize(long defaultValue) {
        return new LongPreference(defaultValue);
    }

    /** Creates a double preference with a default value. */
    protected final DoublePreference initialize(double defaultValue) {
        return new DoublePreference(defaultValue);
    }

    /**
     * The directory holding the JSON settings files. A relative {@code PreferenceDirectory}
     * override is resolved against the working directory, so {@code .prefs} stays beside the
     * application instead of inside the user's home.
     */
    public static Path directory() {
        Path configured = Path.of(I.env("PreferenceDirectory", DIRECTORY));
        Path base = Path.of(System.getProperty("user.dir", "."));
        return (configured.isAbsolute() ? configured : base.resolve(configured)).toAbsolutePath().normalize();
    }

    /** The file backing this settings class. */
    @Override
    public Path locate() {
        return directory().resolve(getClass().getName() + ".json");
    }

    /** Returns the shared instance of the given settings class, restoring it on first access. */
    public static <P extends Preferences> P of(Class<P> type) {
        Preferences existing = CACHE.get(type);
        if (existing != null) {
            return type.cast(existing);
        }
        synchronized (type) {
            existing = CACHE.get(type);
            if (existing != null) {
                return type.cast(existing);
            }
            try {
                java.lang.reflect.Constructor<P> constructor = type.getDeclaredConstructor();
                constructor.setAccessible(true);
                P created = constructor.newInstance();
                created.restore();
                created.auto();
                CACHE.put(type, created);
                return created;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot create preferences: " + type.getName(), e);
            }
        }
    }

    /** Reloads every cached settings object from disk. */
    public static void reload() {
        for (Preferences preferences : CACHE.values()) {
            preferences.restore();
        }
    }

    /** Writes every cached settings object at once, e.g. just before the process exits. */
    public static void storeAll() {
        for (Preferences preferences : CACHE.values()) {
            preferences.store();
        }
    }

    /** Restores this object's settings and re-arms automatic saving. */
    public void refresh() {
        restore();
        auto();
    }

    /** All preference fields with their declared names, in declaration order. */
    public List<Map.Entry<String, Preference<?>>> fields() {
        List<Map.Entry<String, Preference<?>>> found = new ArrayList<>();
        Class<?> type = getClass();
        while (type != null && type != Object.class && type != Preferences.class) {
            for (Field field : type.getDeclaredFields()) {
                if (Preference.class.isAssignableFrom(field.getType())) {
                    try {
                        field.setAccessible(true);
                        found.add(Map.entry(field.getName(), (Preference<?>) field.get(this)));
                    } catch (IllegalAccessException e) {
                        throw new IllegalStateException("Cannot read preference: " + field.getName(), e);
                    }
                }
            }
            type = type.getSuperclass();
        }
        return found;
    }

    private List<Preference<?>> preferences() {
        List<Preference<?>> found = new ArrayList<>();
        for (Map.Entry<String, Preference<?>> entry : fields()) {
            found.add(entry.getValue());
        }
        return found;
    }

    /** Signals every value change in this settings object. */
    public Signal<Object> observe() {
        Signal<Object> signal = Signal.never();
        for (Preference<?> preference : preferences()) {
            signal = signal.merge(preference.observe());
        }
        return signal;
    }

    /** Resets every preference to its default value. */
    public void reset() {
        for (Preference<?> preference : preferences()) {
            preference.reset();
        }
    }

    /** An observable value with a default and optional validation rules. */
    public class Preference<V> extends Variable<V> {

        /** The value used when nothing was stored yet. */
        private V defaultValue;

        /** The validation rules, applied in declaration order. */
        protected final List<Function<V, V>> requirements = new ArrayList<>();

        /** Presentation metadata used to build a settings row automatically. */
        private String label;

        private String description;

        private final List<String> keywords = new ArrayList<>();

        /** Allowed values mapped to their untranslated captions, for a generated combo box. */
        private Map<V, String> options;

        private boolean literalOptionLabels;

        Preference(V defaultValue) {
            super(Objects.requireNonNull(defaultValue, "A preference needs a non-null default value."));
            intercept((old, next) -> {
                for (Function<V, V> requirement : requirements) {
                    next = requirement.apply(next);
                }
                return next;
            });
            require(value -> Objects.requireNonNullElse(value, this.defaultValue));
            this.defaultValue = defaultValue;
        }

        /** Adds a rule which normalises every value assigned to this preference. */
        public Preference<V> require(Function<V, V> requirement) {
            if (requirement != null) {
                requirements.add(requirement);
            }
            return this;
        }

        /** Sets the caption shown by an automatically generated settings row. */
        public Preference<V> label(String source) {
            label = source;
            return this;
        }

        /** Sets the explanation shown below the caption. */
        public Preference<V> description(String source) {
            description = source;
            return this;
        }

        /** Adds search terms for the generated settings row. */
        public Preference<V> keywords(String... words) {
            if (words != null) {
                keywords.addAll(List.of(words));
            }
            return this;
        }

        /** Declares the selectable values and their English captions. */
        public Preference<V> options(Map<V, String> values) {
            options = values == null ? null : Map.copyOf(values);
            literalOptionLabels = false;
            return this;
        }

        /** Declares options whose captions should be displayed verbatim. */
        public Preference<V> literalOptions(Map<V, String> values) {
            options(values);
            literalOptionLabels = true;
            return this;
        }

        /** The selectable values, or null when the value is free-form. */
        public Map<V, String> options() {
            return options;
        }

        public boolean hasLiteralOptionLabels() {
            return literalOptionLabels;
        }

        /** The value used when nothing has been stored. */
        public V defaultValue() {
            return defaultValue;
        }

        public String label() {
            return label;
        }

        public String description() {
            return description;
        }

        public List<String> keywords() {
            return List.copyOf(keywords);
        }

        /** Writes changes into the given sink after a short debounce, skipping equal values. */
        public Preference<V> syncTo(Consumer<V> target) {
            return syncTo(value -> value, target);
        }

        /** Writes converted changes into the given sink after a short debounce. */
        public <R> Preference<V> syncTo(WiseFunction<V, R> converter, Consumer<R> target) {
            if (target != null) {
                observing().debounce(250, TimeUnit.MILLISECONDS).map(converter).diff().to(target);
            }
            return this;
        }

        /** Restores the default value. */
        public final void reset() {
            if (!Objects.equals(defaultValue, get())) {
                set(defaultValue);
            }
        }

        /** Changes the default, updating the current value when it still held the old default. */
        public final void setDefault(V defaultValue) {
            if (Objects.equals(get(), this.defaultValue)) {
                set(defaultValue);
            }
            this.defaultValue = defaultValue;
        }
    }

    /** A preference holding an {@code int}. */
    public class IntPreference extends Preference<Integer> implements IntSupplier {

        private int min = Integer.MIN_VALUE;

        private int max = Integer.MAX_VALUE;

        IntPreference(int defaultValue) {
            super(defaultValue);
        }

        @Override
        public IntPreference require(Function<Integer, Integer> requirement) {
            super.require(requirement);
            return this;
        }

        @Override
        public IntPreference label(String source) {
            super.label(source);
            return this;
        }

        @Override
        public IntPreference description(String source) {
            super.description(source);
            return this;
        }

        @Override
        public IntPreference keywords(String... words) {
            super.keywords(words);
            return this;
        }

        public IntPreference requireMax(int max) {
            this.max = Math.min(this.max, max);
            return require(value -> Math.min(value, max));
        }

        public IntPreference requireMin(int min) {
            this.min = Math.max(this.min, min);
            return require(value -> Math.max(value, min));
        }

        public IntPreference requireBetween(int min, int max) {
            if (max < min) {
                throw new IllegalArgumentException("The minimum value must be less than the maximum value.");
            }
            this.min = min;
            this.max = max;
            return require(value -> Math.max(Math.min(value, max), min));
        }

        public int min() {
            return min;
        }

        public int max() {
            return max;
        }

        @Override
        public int getAsInt() {
            return get();
        }
    }

    /** A preference holding a {@code long}. */
    public class LongPreference extends Preference<Long> implements LongSupplier {

        private long min = Long.MIN_VALUE;

        private long max = Long.MAX_VALUE;

        LongPreference(long defaultValue) {
            super(defaultValue);
        }

        @Override
        public LongPreference require(Function<Long, Long> requirement) {
            super.require(requirement);
            return this;
        }

        @Override
        public LongPreference label(String source) {
            super.label(source);
            return this;
        }

        @Override
        public LongPreference description(String source) {
            super.description(source);
            return this;
        }

        @Override
        public LongPreference keywords(String... words) {
            super.keywords(words);
            return this;
        }

        public LongPreference requireMax(long max) {
            this.max = Math.min(this.max, max);
            return require(value -> Math.min(value, max));
        }

        public LongPreference requireMin(long min) {
            this.min = Math.max(this.min, min);
            return require(value -> Math.max(value, min));
        }

        public LongPreference requireBetween(long min, long max) {
            if (max < min) {
                throw new IllegalArgumentException("The minimum value must be less than the maximum value.");
            }
            this.min = min;
            this.max = max;
            return require(value -> Math.max(Math.min(value, max), min));
        }

        public long min() {
            return min;
        }

        public long max() {
            return max;
        }

        @Override
        public long getAsLong() {
            return get();
        }
    }

    /** A preference holding a {@code double}. */
    public class DoublePreference extends Preference<Double> implements DoubleSupplier {

        private double min = Double.NEGATIVE_INFINITY;

        private double max = Double.POSITIVE_INFINITY;

        DoublePreference(double defaultValue) {
            super(defaultValue);
        }

        @Override
        public DoublePreference require(Function<Double, Double> requirement) {
            super.require(requirement);
            return this;
        }

        @Override
        public DoublePreference label(String source) {
            super.label(source);
            return this;
        }

        @Override
        public DoublePreference description(String source) {
            super.description(source);
            return this;
        }

        @Override
        public DoublePreference keywords(String... words) {
            super.keywords(words);
            return this;
        }

        public DoublePreference requireMax(double max) {
            this.max = Math.min(this.max, max);
            return require(value -> Math.min(value, max));
        }

        public DoublePreference requireMin(double min) {
            this.min = Math.max(this.min, min);
            return require(value -> Math.max(value, min));
        }

        public DoublePreference requireBetween(double min, double max) {
            if (max < min) {
                throw new IllegalArgumentException("The minimum value must be less than the maximum value.");
            }
            this.min = min;
            this.max = max;
            return require(value -> Math.max(Math.min(value, max), min));
        }

        public double min() {
            return min;
        }

        public double max() {
            return max;
        }

        @Override
        public double getAsDouble() {
            return get();
        }
    }

    /** A preference holding a comparable value, e.g. an enum. */
    public class ComparablePreference<V extends Comparable<? super V>> extends Preference<V> {

        ComparablePreference(V defaultValue) {
            super(defaultValue);
        }

        @Override
        public ComparablePreference<V> require(Function<V, V> requirement) {
            super.require(requirement);
            return this;
        }

        @Override
        public ComparablePreference<V> label(String source) {
            super.label(source);
            return this;
        }

        @Override
        public ComparablePreference<V> description(String source) {
            super.description(source);
            return this;
        }

        @Override
        public ComparablePreference<V> keywords(String... words) {
            super.keywords(words);
            return this;
        }

        public ComparablePreference<V> requireMax(V max) {
            Objects.requireNonNull(max);
            return require(value -> value.compareTo(max) < 0 ? value : max);
        }

        public ComparablePreference<V> requireMin(V min) {
            Objects.requireNonNull(min);
            return require(value -> min.compareTo(value) < 0 ? value : min);
        }

        public ComparablePreference<V> requireBetween(V min, V max) {
            Objects.requireNonNull(min);
            Objects.requireNonNull(max);
            if (min.compareTo(max) > 0) {
                throw new IllegalArgumentException("The minimum value must be less than the maximum value.");
            }
            return require(value -> min.compareTo(value) > 0 ? min : max.compareTo(value) < 0 ? max : value);
        }
    }
}
