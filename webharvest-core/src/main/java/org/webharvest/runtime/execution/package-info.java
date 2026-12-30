/**
 * Technology-neutral Core contracts for bounded, partitioned work within one
 * {@link org.webharvest.runtime.session.ExecutionOwner} session.
 *
 * <p>These types define immutable plans, admission limits, worker metadata and outcomes only.
 * They do not provide an executor, scheduler or parallel JDBC implementation. Runtime
 * coordinators enforce {@link org.webharvest.runtime.execution.WorkAdmissionLimits} and
 * install isolated partition workers without sharing the parent mutable variable context.</p>
 */
package org.webharvest.runtime.execution;