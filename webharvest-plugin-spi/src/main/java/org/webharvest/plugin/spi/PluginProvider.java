package org.webharvest.plugin.spi;

/**
 * One host-managed provider handle for a validated provider artifact generation.
 *
 * <p>The host constructs and activates a provider only after descriptor, API/Core
 * compatibility and host-policy checks have succeeded. The host calls
 * {@link #prepare(PluginHostContext)} exactly once before requesting any component
 * instance. In SPI v1 the host serializes calls to this provider and creates a
 * fresh {@link PluginInstance} for each invocation.</p>
 *
 * <p>The host retires all instances and waits for their execution/resource
 * quiescence before calling {@link #close()} exactly once. A provider must not
 * retain or use an instance after returning it to the host.</p>
 *
 * <p>This API is preview/unstable. Implementations must not assume that its
 * binary or source compatibility is guaranteed.</p>
 */
public interface PluginProvider extends AutoCloseable {

    /**
     * Returns the stable provider identity declared by the validated descriptor.
     *
     * @return non-blank provider identity
     */
    String providerId();

    /**
     * Prepares this provider with only the host capabilities granted to it.
     *
     * @param context narrow host context
     * @throws PluginException if preparation fails
     */
    void prepare(PluginHostContext context) throws PluginException;

    /**
     * Creates a new, uninitialized instance for one invocation.
     *
     * <p>This method is called only after successful preparation. The returned
     * instance is never shared with another invocation.</p>
     *
     * @param componentId stable logical component identity
     * @param context narrow host context
     * @return a fresh instance
     * @throws PluginException if the instance cannot be created
     */
    PluginInstance create(String componentId, PluginHostContext context) throws PluginException;

    /**
     * Releases provider resources after all instances have been closed and
     * execution has become quiescent. The host calls this method exactly once.
     *
     * @throws PluginException if provider cleanup fails
     */
    @Override
    void close() throws PluginException;
}
