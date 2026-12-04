package org.webharvest.semantic;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.webharvest.WHConstants;

/**
 * Explicit allowlist of optional extension plugin identities that may be absent from the runtime classpath.
 *
 * <p>A profile entry is considered only when both its canonical namespace URI and local name
 * match the requested element. A matching entry whose implementation class cannot be loaded
 * can be reported as {@link PluginResolutionStatus#UNAVAILABLE_OPTIONAL}; an arbitrary
 * unmatched element remains {@link PluginResolutionStatus#UNKNOWN_ELEMENT}.</p>
 *
 * <p>Element names follow catalog metadata (for example, {@code db}, not {@code database},
 * and {@code web-browser} for {@code WebBrowserPlugin}).</p>
 */
public final class OptionalPluginProfile {
    private final List<Entry> entries;

    /**
     * Creates a profile from the supplied optional plugin identities.
     *
     * @param entries optional plugin entries to retain in lookup order
     * @throws NullPointerException if {@code entries} is {@code null} or contains {@code null}
     */
    public OptionalPluginProfile(List<Entry> entries) {
        Objects.requireNonNull(entries, "entries");
        this.entries = List.copyOf(entries);
    }

    /**
     * Creates an empty profile that never classifies an element as an unavailable optional plugin.
     *
     * @return profile with no optional plugin entries
     */
    public static OptionalPluginProfile empty() {
        return new OptionalPluginProfile(List.of());
    }

    /**
     * Creates the standard profile of optional extension modules.
     *
     * <p>The entries cover FTP, mail, database, ZIP, and web-browser plugins. Their
     * namespace URIs and local names match the corresponding plugin metadata.</p>
     *
     * @return profile containing the known optional extension identities
     */
    public static OptionalPluginProfile knownExtensions() {
        List<Entry> list = new ArrayList<>();
        list.add(new Entry(WHConstants.XMLNS_CORE, "ftp", "org.webharvest.plugin.ftp.FtpPlugin"));
        list.add(new Entry(WHConstants.XMLNS_CORE, "mail", "org.webharvest.plugin.mail.MailPlugin"));
        list.add(new Entry(WHConstants.XMLNS_CORE, "db", "org.webharvest.plugin.db.DatabasePlugin"));
        list.add(new Entry("http://org.webharvest/schema/2.1/zip", "zip", "org.webharvest.plugin.zip.ZipPlugin"));
        list.add(new Entry(WHConstants.XMLNS_CORE, "web-browser",
                "org.webharvest.plugin.webbrowser.WebBrowserPlugin"));
        return new OptionalPluginProfile(list);
    }

    /**
     * Returns the optional plugin entries in their configured lookup order.
     *
     * @return immutable list of profile entries
     */
    public List<Entry> getEntries() {
        return entries;
    }

    /**
     * Finds the first entry matching a canonical namespace URI and local element name.
     *
     * @param canonicalNamespaceUri canonical namespace URI to match
     * @param localName local element name to match
     * @return matching profile entry, or empty when no entry has both values
     * @throws NullPointerException if either lookup value is {@code null}
     */
    public Optional<Entry> find(String canonicalNamespaceUri, String localName) {
        Objects.requireNonNull(canonicalNamespaceUri, "canonicalNamespaceUri");
        Objects.requireNonNull(localName, "localName");
        for (Entry entry : entries) {
            if (entry.namespaceUri.equals(canonicalNamespaceUri) && entry.localName.equals(localName)) {
                return Optional.of(entry);
            }
        }
        return Optional.empty();
    }

    /**
     * Checks whether a class can be loaded by its fully qualified name.
     *
     * <p>The check uses {@link Class#forName(String)}. A class-not-found or linkage
     * failure is reported as {@code false}; other unchecked failures are not swallowed.</p>
     *
     * @param className fully qualified class name to load
     * @return {@code true} when the class loads successfully; {@code false} when it is not found or linkage fails
     * @throws NullPointerException if {@code className} is {@code null}
     */
    public static boolean isClassPresent(String className) {
        Objects.requireNonNull(className, "className");
        try {
            Class.forName(className);
            return true;
        } catch (ClassNotFoundException | LinkageError ex) {
            return false;
        }
    }

    /**
     * Immutable identity of one optional extension plugin.
     *
     * <p>Entries match using all three fields: namespace URI, local element name,
     * and fully qualified implementation class name.</p>
     */
    public static final class Entry {
        private final String namespaceUri;
        private final String localName;
        private final String className;

        /**
         * Creates an optional plugin identity.
         *
         * @param namespaceUri canonical namespace URI; the empty string is permitted
         * @param localName local XML element name; must not be empty
         * @param className fully qualified implementation class name; must not be empty
         * @throws NullPointerException if any argument is {@code null}
         * @throws IllegalArgumentException if {@code localName} or {@code className} is empty
         */
        public Entry(String namespaceUri, String localName, String className) {
            this.namespaceUri = Objects.requireNonNull(namespaceUri, "namespaceUri");
            this.localName = Objects.requireNonNull(localName, "localName");
            this.className = Objects.requireNonNull(className, "className");
            if (localName.isEmpty() || className.isEmpty()) {
                throw new IllegalArgumentException("localName and className must be non-empty");
            }
        }

        /**
         * Returns the canonical namespace URI for this entry.
         *
         * @return namespace URI
         */
        public String getNamespaceUri() {
            return namespaceUri;
        }

        /**
         * Returns the local XML element name for this entry.
         *
         * @return local element name
         */
        public String getLocalName() {
            return localName;
        }

        /**
         * Returns the fully qualified plugin implementation class name.
         *
         * @return implementation class name
         */
        public String getClassName() {
            return className;
        }

        /**
         * Checks whether this entry's implementation class can be loaded.
         *
         * @return {@code true} when the class loads successfully; {@code false} when it is not found or linkage fails
         */
        public boolean isClassPresent() {
            return OptionalPluginProfile.isClassPresent(className);
        }

        /**
         * Compares this entry with another object using namespace URI, local name, and class name.
         *
         * @param other object to compare
         * @return {@code true} when {@code other} is an entry with the same three identity fields
         */
        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Entry)) {
                return false;
            }
            Entry that = (Entry) other;
            return namespaceUri.equals(that.namespaceUri)
                    && localName.equals(that.localName)
                    && className.equals(that.className);
        }

        /**
         * Returns a hash code derived from the namespace URI, local name, and class name.
         *
         * @return hash code consistent with {@link #equals(Object)}
         */
        @Override
        public int hashCode() {
            return Objects.hash(namespaceUri, localName, className);
        }

        /**
         * Returns a diagnostic representation of this entry.
         *
         * @return entry in {@code {namespaceUri}localName -> className} form
         */
        @Override
        public String toString() {
            return "{" + namespaceUri + "}" + localName + " -> " + className;
        }
    }
}
