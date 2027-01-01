/*
 * Copyright (c) 2006-2026 the original author or authors.
 */

package org.webharvest.runtime.extension.artifact;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarInputStream;

/**
 * Loads extension JAR entries from an immutable byte buffer verified against store metadata.
 *
 * <p>Does not read the managed store path after construction; callers must supply bytes from
 * {@link ManagedExtensionDirectory#readVerifiedArtifactBytes(PromotedArtifact)}.</p>
 */
final class ManagedExtensionVerifiedJarClassLoader extends ClassLoader {

    private final Map<String, byte[]> classBytesByName = new HashMap<>();
    private final Map<String, byte[]> resourceBytesByPath = new HashMap<>();

    /**
     * @param verifiedJarBytes immutable JAR content
     * @param parent parent loader for SPI/API types
     * @throws IOException when the buffer is not a readable JAR
     */
    ManagedExtensionVerifiedJarClassLoader(byte[] verifiedJarBytes, ClassLoader parent) throws IOException {
        super(parent);
        indexJar(verifiedJarBytes);
    }

    private void indexJar(byte[] verifiedJarBytes) throws IOException {
        try (JarInputStream jarStream = new JarInputStream(new ByteArrayInputStream(verifiedJarBytes))) {
            JarEntry entry;
            while ((entry = jarStream.getNextJarEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                byte[] payload = jarStream.readAllBytes();
                String path = entry.getName();
                resourceBytesByPath.put(path, payload);
                if (path.endsWith(".class")) {
                    String className = path.substring(0, path.length() - 6).replace('/', '.');
                    classBytesByName.put(className, payload);
                }
            }
        }
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        byte[] bytes = classBytesByName.get(name);
        if (bytes == null) {
            throw new ClassNotFoundException(name);
        }
        return defineClass(name, bytes, 0, bytes.length);
    }

    @Override
    public URL getResource(String name) {
        if (!resourceBytesByPath.containsKey(name)) {
            return super.getResource(name);
        }
        try {
            return new URL("mem", "", -1, name, new InMemoryResourceHandler(resourceBytesByPath.get(name)));
        } catch (java.net.MalformedURLException failure) {
            return null;
        }
    }

    @Override
    public Enumeration<URL> getResources(String name) throws IOException {
        URL resource = getResource(name);
        if (resource == null) {
            return Collections.emptyEnumeration();
        }
        return Collections.enumeration(Collections.singletonList(resource));
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        byte[] bytes = resourceBytesByPath.get(name);
        if (bytes == null) {
            return super.getResourceAsStream(name);
        }
        return new ByteArrayInputStream(bytes);
    }

    private static final class InMemoryResourceHandler extends URLStreamHandler {
        private final byte[] payload;

        private InMemoryResourceHandler(byte[] payload) {
            this.payload = payload;
        }

        @Override
        protected URLConnection openConnection(URL url) {
            return new URLConnection(url) {
                @Override
                public void connect() {
                    // no-op for in-memory payload
                }

                @Override
                public InputStream getInputStream() {
                    return new ByteArrayInputStream(payload);
                }
            };
        }
    }
}