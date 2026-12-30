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

    /** Read-side snapshot/consistency expectation passed to adapters. */
    public enum ReadConsistency {
        SNAPSHOT_REQUIRED,
        SNAPSHOT_PREFERRED,
        BEST_EFFORT
    }

    /** Write-side transaction boundary expectation passed to adapters. */
    public enum WriteTransactionBoundary {
        /** Each partition commits independently unless the adapter states otherwise. */
        NONE,
        /** Adapter should use one transaction per partition when possible. */
        PER_PARTITION
    }

    public enum Kind {
        READ,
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

    public static WorkSemantics read(ReadConsistency consistency) {
        return new WorkSemantics(Kind.READ, Objects.requireNonNull(consistency), null);
    }

    public static WorkSemantics write(WriteTransactionBoundary transactionBoundary) {
        return new WorkSemantics(Kind.WRITE, null, Objects.requireNonNull(transactionBoundary));
    }

    public Kind getKind() {
        return kind;
    }

    public ReadConsistency getReadConsistency() {
        return readConsistency;
    }

    public WriteTransactionBoundary getWriteTransactionBoundary() {
        return writeTransactionBoundary;
    }
}