/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.Objects;

/**
 * Technology-neutral consistency and transaction semantics for a partitioned plan.
 *
 * <p>Read and write semantics are intentionally distinct. Core records the
 * requirement but does not manufacture database snapshots or transactions;
 * adapters must reject requirements they cannot honour.</p>
 */
public final class WorkSemantics {

    /** Identifies whether a plan reads source data or performs writes. */
    public enum Kind {
        /** Partitions read from a source. */
        READ,
        /** Partitions perform independent write operations. */
        WRITE
    }

    /** Requested consistency guarantee for partitioned reads. */
    public enum ReadConsistency {
        /**
         * Every partition must observe one consistent source snapshot. An adapter
         * that cannot provide this guarantee must reject the plan before starting
         * any partition.
         */
        SNAPSHOT_REQUIRED,
        /**
         * Partitions may observe source state at different times. Core provides no
         * cross-partition snapshot guarantee.
         */
        BEST_EFFORT
    }

    /** Transaction boundary requested for partitioned writes. */
    public enum WriteTransactionBoundary {
        /**
         * No transaction guarantee is requested or provided by the plan.
         */
        NONE,
        /**
         * Each partition may commit independently. This does not imply atomicity
         * across partitions or rollback of already committed partitions.
         */
        PER_PARTITION
    }

    private final Kind kind;
    private final ReadConsistency readConsistency;
    private final WriteTransactionBoundary writeTransactionBoundary;

    private WorkSemantics(final Kind kind, final ReadConsistency readConsistency,
                          final WriteTransactionBoundary writeTransactionBoundary) {
        this.kind = kind;
        this.readConsistency = readConsistency;
        this.writeTransactionBoundary = writeTransactionBoundary;
    }

    /**
     * Creates read semantics with an explicit snapshot requirement.
     *
     * @param consistency required read consistency
     * @return immutable read semantics
     * @throws NullPointerException when consistency is {@code null}
     */
    public static WorkSemantics read(final ReadConsistency consistency) {
        return new WorkSemantics(Kind.READ,
            Objects.requireNonNull(consistency, "Read consistency cannot be null"), null);
    }

    /**
     * Creates write semantics with an explicit transaction boundary.
     *
     * @param boundary requested write transaction boundary
     * @return immutable write semantics
     * @throws NullPointerException when boundary is {@code null}
     */
    public static WorkSemantics write(final WriteTransactionBoundary boundary) {
        return new WorkSemantics(Kind.WRITE, null,
            Objects.requireNonNull(boundary, "Write transaction boundary cannot be null"));
    }

    /**
     * Returns the read/write kind of this plan.
     *
     * @return work kind
     */
    public Kind getKind() {
        return kind;
    }

    /**
     * Returns the read consistency requirement.
     *
     * @return read consistency
     * @throws IllegalStateException when this describes a write plan
     */
    public ReadConsistency getReadConsistency() {
        if (kind != Kind.READ) {
            throw new IllegalStateException("Write semantics have no read consistency");
        }
        return readConsistency;
    }

    /**
     * Returns the write transaction boundary.
     *
     * @return write transaction boundary
     * @throws IllegalStateException when this describes a read plan
     */
    public WriteTransactionBoundary getWriteTransactionBoundary() {
        if (kind != Kind.WRITE) {
            throw new IllegalStateException("Read semantics have no write transaction boundary");
        }
        return writeTransactionBoundary;
    }

    /**
     * Compares work semantics by kind and the applicable consistency boundary.
     *
     * @param other object to compare
     * @return {@code true} when both semantics describe the same contract
     */
    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof WorkSemantics)) {
            return false;
        }
        WorkSemantics that = (WorkSemantics) other;
        return kind == that.kind
            && readConsistency == that.readConsistency
            && writeTransactionBoundary == that.writeTransactionBoundary;
    }

    /**
     * Returns a hash code consistent with {@link #equals(Object)}.
     *
     * @return hash code
     */
    @Override
    public int hashCode() {
        return Objects.hash(kind, readConsistency, writeTransactionBoundary);
    }
}
