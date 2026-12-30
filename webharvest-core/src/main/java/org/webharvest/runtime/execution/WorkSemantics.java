/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.runtime.execution;

import java.util.Objects;

/**
 * Declares read versus write workload semantics for a partitioned plan.
 *
 * <p>Core records the requirement; adapters interpret consistency and transaction
 * boundaries. Core does not guarantee cross-partition atomicity for writes.</p>
 */
public final class WorkSemantics {

    /**
     * Read-side snapshot/consistency expectation passed to adapters.
     */
    public enum ReadConsistency {
        /** Adapter must execute under one consistent snapshot when possible. */
        SNAPSHOT_REQUIRED,
        /** Adapter should prefer a snapshot but may degrade when unavailable. */
        SNAPSHOT_PREFERRED,
        /** Adapter may use best-effort consistency. */
        BEST_EFFORT
    }

    /**
     * Write-side transaction boundary expectation passed to adapters.
     */
    public enum WriteTransactionBoundary {
        /** Each partition commits independently unless the adapter states otherwise. */
        NONE,
        /** Adapter should use one transaction per partition when possible. */
        PER_PARTITION
    }

    /**
     * Workload kind for a partitioned plan.
     */
    public enum Kind {
        /** Partitioned read semantics apply. */
        READ,
        /** Parallel write semantics apply. */
        WRITE
    }

    private final Kind kind;
    private final ReadConsistency readConsistency;
    private final WriteTransactionBoundary writeTransactionBoundary;

    private WorkSemantics(Kind kind,
                          ReadConsistency readConsistency,
                          WriteTransactionBoundary writeTransactionBoundary) {
        this.kind = Objects.requireNonNull(kind, "Work semantics kind cannot be null");
        this.readConsistency = readConsistency;
        this.writeTransactionBoundary = writeTransactionBoundary;
        if (kind == Kind.READ) {
            if (readConsistency == null) {
                throw new IllegalArgumentException("Read consistency is required for READ semantics");
            }
            if (writeTransactionBoundary != null) {
                throw new IllegalArgumentException("Write transaction boundary must be absent for READ semantics");
            }
        } else {
            if (writeTransactionBoundary == null) {
                throw new IllegalArgumentException("Write transaction boundary is required for WRITE semantics");
            }
            if (readConsistency != null) {
                throw new IllegalArgumentException("Read consistency must be absent for WRITE semantics");
            }
        }
    }

    /**
     * Creates read semantics with an explicit consistency requirement.
     *
     * @param consistency read consistency requirement for adapters
     * @return read semantics value
     */
    public static WorkSemantics read(ReadConsistency consistency) {
        return new WorkSemantics(Kind.READ, Objects.requireNonNull(consistency), null);
    }

    /**
     * Creates write semantics with an explicit transaction boundary requirement.
     *
     * @param transactionBoundary write transaction boundary requirement for adapters
     * @return write semantics value
     */
    public static WorkSemantics write(WriteTransactionBoundary transactionBoundary) {
        return new WorkSemantics(Kind.WRITE, null, Objects.requireNonNull(transactionBoundary));
    }

    /**
     * Returns whether this policy describes read or write work.
     *
     * @return workload kind
     */
    public Kind getKind() {
        return kind;
    }

    /**
     * Returns read consistency when {@link #getKind()} is {@link Kind#READ}.
     *
     * @return read consistency, or {@code null} for write semantics
     */
    public ReadConsistency getReadConsistency() {
        return readConsistency;
    }

    /**
     * Returns write boundary when {@link #getKind()} is {@link Kind#WRITE}.
     *
     * @return write transaction boundary, or {@code null} for read semantics
     */
    public WriteTransactionBoundary getWriteTransactionBoundary() {
        return writeTransactionBoundary;
    }
}