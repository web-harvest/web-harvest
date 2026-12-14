package org.webharvest.plugin.spi;

/**
 * A fresh executable instance owned by one plugin invocation.
 *
 * <p>The host creates a new instance for every invocation, calls
 * {@link #initialize(PluginConfiguration)} once, and calls
 * {@link #execute(PluginInvocation)} only after initialization succeeds.
 * Instances are single-threaded and are never reused or invoked concurrently
 * in SPI v1.</p>
 *
 * <p>The host calls {@link #close()} exactly once, including when initialization
 * fails after partially acquiring resources. The host must not close the
 * provider until all its instances have closed and their execution/resources
 * are quiescent.</p>
 */
public interface PluginInstance extends AutoCloseable {

    /**
     * Initializes this instance exactly once.
     *
     * @param configuration immutable invocation configuration
     * @throws PluginException if initialization fails; the host still closes
     *                          this instance exactly once
     */
    void initialize(PluginConfiguration configuration) throws PluginException;

    /**
     * Executes this invocation after successful initialization.
     *
     * <p>Implementations must propagate interruption as
     * {@link InterruptedException}; they must not translate it into an ordinary
     * plugin failure.</p>
     *
     * @param invocation immutable invocation inputs
     * @return immutable result
     * @throws PluginException for an ordinary plugin execution failure
     * @throws InterruptedException when execution is interrupted or cancelled
     */
    PluginResult execute(PluginInvocation invocation)
            throws PluginException, InterruptedException;

    /**
     * Releases instance-owned resources. The host calls this exactly once,
     * even after partial initialization failure.
     *
     * @throws PluginException if cleanup fails
     */
    @Override
    void close() throws PluginException;
}
