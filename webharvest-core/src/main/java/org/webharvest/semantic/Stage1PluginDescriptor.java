package org.webharvest.semantic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.webharvest.plugin.metadata.PluginDescriptor;
import org.webharvest.plugin.spi.PluginDescriptorConfigurationSchema;
import org.webharvest.plugin.spi.PluginDescriptorProjection;
import org.webharvest.plugin.spi.PluginProviderDescriptor;
import org.webharvest.plugin.spi.PluginXmlCompositionConstraints;

/**
 * Immutable Stage-1 view of a catalog plugin descriptor, including the structural
 * schema snapshot needed by later validation (Agent B2).
 *
 * <p>When {@code extensions.schema} is absent, {@link #hasReliableSchema()} is
 * {@code false}. Schema-derived attribute and required-sub-element lists are empty,
 * and {@link #getAllowsBody()} is empty rather than inferred. Catalog semantics may
 * still supply root-placement, allowed-child and required-parent information.
 *
 * <p>Sub-element and parent names in the legacy string lists are local names as
 * declared by the catalog (namespace-unaware as stored today). The separate
 * {@link QualifiedName} lists retain namespace-qualified identities when explicitly
 * supplied.
 *
 * @see PluginDescriptor
 */
public final class Stage1PluginDescriptor {
    private final String id;
    private final String namespaceUri;
    private final String localName;
    private final String className;
    private final boolean reliableSchema;
    private final List<String> requiredAttributes;
    private final List<String> optionalAttributes;
    private final List<AttributeDefinition> attributeDefinitions;
    private final List<String> allowedSubElements;
    private final List<String> requiredSubElements;
    private final Optional<Boolean> allowsBody;
    private final Optional<Boolean> canAppearAtRoot;
    private final List<String> requiredParents;
    private final List<QualifiedName> allowedChildNames;
    private final List<QualifiedName> requiredChildNames;
    private final List<QualifiedName> requiredParentNames;
    private final ChildPolicy childPolicy;
    private final ChildPolicyProvenance childPolicyProvenance;

    private Stage1PluginDescriptor(Builder builder) {
        this.id = Objects.requireNonNull(builder.id, "id");
        this.namespaceUri = builder.namespaceUri == null ? "" : builder.namespaceUri;
        this.localName = Objects.requireNonNull(builder.localName, "localName");
        this.className = Objects.requireNonNull(builder.className, "className");
        this.reliableSchema = builder.reliableSchema;
        this.requiredAttributes = List.copyOf(builder.requiredAttributes);
        this.optionalAttributes = List.copyOf(builder.optionalAttributes);
        this.attributeDefinitions = List.copyOf(builder.attributeDefinitions);
        this.allowedSubElements = List.copyOf(builder.allowedSubElements);
        this.requiredSubElements = List.copyOf(builder.requiredSubElements);
        this.allowsBody = builder.allowsBody;
        this.canAppearAtRoot = builder.canAppearAtRoot;
        this.requiredParents = List.copyOf(builder.requiredParents);
        this.allowedChildNames = List.copyOf(builder.allowedChildNames);
        this.requiredChildNames = List.copyOf(builder.requiredChildNames);
        this.requiredParentNames = List.copyOf(builder.requiredParentNames);
        this.childPolicy = Objects.requireNonNull(builder.childPolicy, "childPolicy");
        this.childPolicyProvenance = Objects.requireNonNull(builder.childPolicyProvenance, "childPolicyProvenance");
        if (this.childPolicy == ChildPolicy.ANY_CHILD
                && this.childPolicyProvenance != ChildPolicyProvenance.EXPLICIT_VISUAL_METADATA) {
            throw new IllegalArgumentException(
                    "ANY_CHILD requires EXPLICIT_VISUAL_METADATA provenance");
        }
        if (this.childPolicy == ChildPolicy.FORBID_CHILDREN
                && this.childPolicyProvenance != ChildPolicyProvenance.EXPLICIT_CLOSED_POLICY) {
            throw new IllegalArgumentException(
                    "FORBID_CHILDREN requires EXPLICIT_CLOSED_POLICY provenance");
        }
    }

    /**
     * Projects one registry-generation component into a Stage-1 descriptor.
     *
     * <p>Does not load plugin implementation classes. The class name is a stable
     * descriptor-only placeholder for identity and indexing.
     *
     * @param component descriptor snapshot component
     * @return immutable Stage-1 descriptor
     * @throws NullPointerException if {@code component} is {@code null}
     */
    public static Stage1PluginDescriptor fromProjectedComponent(
            PluginDescriptorProjection.ProjectedComponent component) {
        Objects.requireNonNull(component, "component");
        PluginProviderDescriptor.XmlName xmlName = component.xmlName();
        String namespaceUri = xmlName.namespaceUri();
        if (namespaceUri == null || namespaceUri.isEmpty()) {
            namespaceUri = org.webharvest.WHConstants.XMLNS_CORE;
        }
        Builder builder = builder()
                .id(component.pluginId())
                .namespaceUri(namespaceUri)
                .localName(xmlName.localName())
                .className("descriptor-only:" + component.pluginId());

        PluginXmlCompositionConstraints constraints = component.xmlConstraints();
        builder.requiredParents(localNames(constraints.requiredParents()));
        builder.allowedSubElements(localNames(constraints.allowedChildren()));
        builder.requiredSubElements(localNames(constraints.requiredChildren()));
        builder.allowedChildNames(qualifiedNames(constraints.allowedChildren()));
        builder.requiredChildNames(qualifiedNames(constraints.requiredChildren()));
        builder.requiredParentNames(qualifiedNames(constraints.requiredParents()));
        applyProjectedChildPolicy(builder, constraints.childPolicy());
        applyProjectedBodyPolicy(builder, constraints.bodyPolicy());

        PluginDescriptorConfigurationSchema configurationSchema = component.configurationSchema();
        List<PluginDescriptorConfigurationSchema.Property> properties = configurationSchema.properties();
        boolean hasConfigurationSchema = !properties.isEmpty();
        builder.reliableSchema(hasConfigurationSchema);
        if (hasConfigurationSchema) {
            List<AttributeDefinition> attributeDefinitions = new ArrayList<>();
            for (PluginDescriptorConfigurationSchema.Property property : properties) {
                attributeDefinitions.add(new AttributeDefinition(
                        property.name(),
                        mapValueType(property.valueType()),
                        property.required(),
                        List.of(),
                        null,
                        null,
                        null));
            }
            builder.attributeDefinitions(attributeDefinitions);
        }
        return builder.build();
    }

    private static List<String> localNames(List<PluginProviderDescriptor.XmlName> names) {
        List<String> localNames = new ArrayList<>();
        for (PluginProviderDescriptor.XmlName name : names) {
            localNames.add(name.localName());
        }
        return localNames;
    }

    private static List<QualifiedName> qualifiedNames(List<PluginProviderDescriptor.XmlName> names) {
        List<QualifiedName> qualified = new ArrayList<>();
        for (PluginProviderDescriptor.XmlName name : names) {
            qualified.add(new QualifiedName(name.namespaceUri(), name.localName(), ""));
        }
        return qualified;
    }

    private static void applyProjectedChildPolicy(
            Builder builder, PluginXmlCompositionConstraints.ChildPolicy policy) {
        switch (policy) {
            case ALLOW_LIST:
                builder.childPolicy(ChildPolicy.ALLOW_LIST, ChildPolicyProvenance.SCHEMA_ALLOW_LIST);
                break;
            case FORBID_CHILDREN:
                builder.childPolicy(ChildPolicy.FORBID_CHILDREN, ChildPolicyProvenance.EXPLICIT_CLOSED_POLICY);
                break;
            case ANY_CHILD:
                builder.childPolicy(ChildPolicy.ANY_CHILD, ChildPolicyProvenance.EXPLICIT_VISUAL_METADATA);
                break;
            case UNKNOWN:
            default:
                builder.childPolicy(ChildPolicy.UNKNOWN, ChildPolicyProvenance.MISSING_METADATA);
                break;
        }
    }

    private static void applyProjectedBodyPolicy(
            Builder builder, PluginXmlCompositionConstraints.BodyPolicy policy) {
        switch (policy) {
            case FORBID_BODY:
                builder.allowsBody(false);
                break;
            case TEXT_ONLY:
            case ELEMENTS_ONLY:
            case MIXED:
                builder.allowsBody(true);
                break;
            case UNKNOWN:
            default:
                break;
        }
    }

    private static String mapValueType(PluginDescriptorConfigurationSchema.ValueType valueType) {
        return valueType == null ? "STRING" : valueType.name();
    }

    /**
     * Core-owned structural descriptor for the {@code &lt;config&gt;} document root.
     *
     * <p>The element is executed by {@link org.webharvest.runtime.RootConfigurationExecutor},
     * not dispatch registry admission, so it is absent from
     * {@link org.webharvest.plugin.spi.PluginRegistryMetadataCatalog}. Generation-bound
     * indexes must include this root without consulting the global metadata catalog.
     *
     * @return immutable Stage-1 descriptor aligned with the catalog projection for {@code config}
     */
    public static Stage1PluginDescriptor forStructuralConfigRoot() {
        return builder()
                .id("config")
                .namespaceUri(org.webharvest.WHConstants.XMLNS_CORE)
                .localName("config")
                .className("org.webharvest.plugin.core.ConfigPlugin")
                .reliableSchema(true)
                .optionalAttributes(List.of("charset", "scriptlang"))
                .canAppearAtRoot(true)
                .childPolicy(ChildPolicy.UNKNOWN, ChildPolicyProvenance.MISSING_METADATA)
                .build();
    }

    /**
     * Builds a Stage-1 view from a catalog {@link PluginDescriptor}.
     *
     * <p>Namespace comes from {@code extensions.namespace} when it is a string;
     * otherwise the empty namespace is used. Structural fields are read from
     * {@code extensions.schema} when it is a map. Catalog semantics are applied
     * independently, including root-placement and child-policy information.
     *
     * @param catalog source catalog descriptor; must not be {@code null}
     * @return immutable Stage-1 descriptor snapshot
     * @throws NullPointerException if {@code catalog} is {@code null}, or required
     *         descriptor identity fields are absent
     */
    @SuppressWarnings("unchecked")
    public static Stage1PluginDescriptor fromCatalog(PluginDescriptor catalog) {
        Objects.requireNonNull(catalog, "catalog");
        Map<String, Object> extensions = catalog.getExtensions();
        Object ns = extensions.get("namespace");
        String namespaceUri = ns instanceof String ? (String) ns : "";

        Builder builder = builder()
                .id(catalog.getId())
                .namespaceUri(namespaceUri)
                .localName(catalog.getElementName())
                .className(catalog.getClassName());

        Object schemaObj = extensions.get("schema");
        if (!(schemaObj instanceof Map)) {
            builder.reliableSchema(false);
            applyCatalogSemantics(builder, catalog.getSemantics());
            return builder.build();
        }

        Map<String, Object> schema = (Map<String, Object>) schemaObj;
        builder.reliableSchema(true);
        builder.requiredAttributes(stringList(schema.get("requiredAttributes")));
        builder.optionalAttributes(stringList(schema.get("optionalAttributes")));
        builder.allowedSubElements(stringList(schema.get("allowedSubElements")));
        builder.requiredSubElements(stringList(schema.get("requiredSubElements")));
        builder.requiredParents(stringList(schema.get("requiredParents")));

        if (schema.containsKey("allowsBody")) {
            builder.allowsBody(asBoolean(schema.get("allowsBody")));
        }
        if (schema.containsKey("canAppearAtRoot")) {
            builder.canAppearAtRoot(asBoolean(schema.get("canAppearAtRoot")));
        }

        Object attrDefs = schema.get("attributeDefinitions");
        if (attrDefs instanceof List) {
            List<AttributeDefinition> parsed = new ArrayList<>();
            for (Object item : (List<?>) attrDefs) {
                if (item instanceof Map) {
                    parsed.add(AttributeDefinition.fromMap((Map<String, Object>) item));
                }
            }
            builder.attributeDefinitions(parsed);
        }
        applyCatalogSemantics(builder, catalog.getSemantics());
        return builder.build();
    }

    private static void applyCatalogSemantics(Builder builder,
            org.webharvest.plugin.metadata.PluginSemantics semantics) {
        if (semantics != null) {
            // Root placement is an independent catalog semantic, not part of schema reliability.
            builder.canAppearAtRoot(semantics.canAppearAtRoot());
            List<String> catalogParents = semantics.getRequiredParentTypes();
            if (catalogParents != null && !catalogParents.isEmpty()) {
                // Catalog semantics is the schema + visual metadata union.
                builder.requiredParents(catalogParents);
            }
            List<String> catalogChildren = semantics.getAllowedChildTypes();
            if (catalogChildren != null && !catalogChildren.isEmpty()) {
                // Catalog semantics contains the schema + visual metadata union.
                // Preserve it even when an explicit ANY_CHILD policy takes precedence.
                builder.allowedSubElements(catalogChildren);
            }
            if (semantics.explicitlyAcceptsAnyChild()) {
                builder.childPolicy(ChildPolicy.ANY_CHILD, ChildPolicyProvenance.EXPLICIT_VISUAL_METADATA);
                return;
            }
            if (catalogChildren != null && !catalogChildren.isEmpty()) {
                builder.childPolicy(ChildPolicy.ALLOW_LIST, ChildPolicyProvenance.CATALOG_SEMANTICS);
                return;
            }
            if (semantics.acceptsAnyChild()) {
                // Legacy BODY_EVALUATOR inference is not structural authority.
                builder.childPolicy(ChildPolicy.UNKNOWN, ChildPolicyProvenance.LEGACY_BODY_HEURISTIC);
                return;
            }
        }
        if (!builder.allowedSubElements.isEmpty()) {
            builder.childPolicy(ChildPolicy.ALLOW_LIST, ChildPolicyProvenance.SCHEMA_ALLOW_LIST);
        } else {
            builder.childPolicy(ChildPolicy.UNKNOWN, ChildPolicyProvenance.MISSING_METADATA);
        }
    }

    /**
     * Creates a builder with the default Stage-1 descriptor values.
     *
     * @return a new mutable builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns the catalog descriptor identifier.
     *
     * @return stable plugin descriptor identifier
     */
    public String getId() {
        return id;
    }

    /**
     * Returns the namespace URI projected from {@code extensions.namespace}.
     *
     * @return namespace URI, or the empty string when the catalog value is absent
     *         or is not a string
     */
    public String getNamespaceUri() {
        return namespaceUri;
    }

    /**
     * Returns the XML element local name from the catalog descriptor.
     *
     * @return element local name
     */
    public String getLocalName() {
        return localName;
    }

    /**
     * Returns the fully qualified implementation class name from the catalog.
     *
     * @return implementation class name
     */
    public String getClassName() {
        return className;
    }

    /**
     * Reports whether the catalog supplied {@code extensions.schema} as a map.
     *
     * @return {@code true} when a schema extension was present; otherwise {@code false}
     */
    public boolean hasReliableSchema() {
        return reliableSchema;
    }

    /**
     * Returns the schema-declared required attribute names.
     *
     * @return immutable required-attribute list; empty when no schema data supplied it
     */
    public List<String> getRequiredAttributes() {
        return requiredAttributes;
    }

    /**
     * Returns the schema-declared optional attribute names.
     *
     * @return immutable optional-attribute list; empty when no schema data supplied it
     */
    public List<String> getOptionalAttributes() {
        return optionalAttributes;
    }

    /**
     * Returns the union of required and optional attribute names, plus names from
     * {@link #getAttributeDefinitions()} when the lists alone are incomplete.
     *
     * @return unmodifiable set of known attribute names, preserving first-seen order
     */
    public Set<String> getKnownAttributeNames() {
        LinkedHashSet<String> names = new LinkedHashSet<>();
        names.addAll(requiredAttributes);
        names.addAll(optionalAttributes);
        for (AttributeDefinition def : attributeDefinitions) {
            names.add(def.getName());
        }
        return Collections.unmodifiableSet(names);
    }

    /**
     * Returns the attribute constraints parsed from the catalog schema.
     *
     * @return immutable attribute-definition list
     */
    public List<AttributeDefinition> getAttributeDefinitions() {
        return attributeDefinitions;
    }

    /**
     * Returns allowed child element names as namespace-unaware local names.
     *
     * <p>The list may combine schema-declared names with names supplied by catalog
     * semantics; it is not a set of namespace-qualified identities.
     *
     * @return immutable allowed-child local-name list
     */
    public List<String> getAllowedSubElements() {
        return allowedSubElements;
    }

    /**
     * Returns required child element names as namespace-unaware local names.
     *
     * @return immutable required-child local-name list
     */
    public List<String> getRequiredSubElements() {
        return requiredSubElements;
    }

    /**
     * Returns the schema's body-content flag when one was supplied.
     *
     * @return body-content flag, or empty when the schema did not provide it
     */
    public Optional<Boolean> getAllowsBody() {
        return allowsBody;
    }

    /**
     * Returns the root-placement flag supplied by the schema or catalog semantics.
     *
     * @return root-placement flag, or empty when neither source supplied a value
     */
    public Optional<Boolean> getCanAppearAtRoot() {
        return canAppearAtRoot;
    }

    /**
     * Returns required parent names as namespace-unaware local names.
     *
     * <p>The list may be supplied by catalog semantics even when a schema extension
     * is absent.
     *
     * @return immutable required-parent local-name list
     */
    public List<String> getRequiredParents() {
        return requiredParents;
    }

    /**
     * Returns explicitly supplied namespace-qualified allowed child identities.
     *
     * <p>These are separate from {@link #getAllowedSubElements()}, which contains
     * legacy namespace-unaware local names. Catalog projection does not promote
     * those local names into qualified identities.
     *
     * @return immutable allowed-child name list
     */
    public List<QualifiedName> getAllowedChildNames() { return allowedChildNames; }

    /**
     * Returns explicitly supplied namespace-qualified required child identities.
     *
     * @return immutable required-child name list
     */
    public List<QualifiedName> getRequiredChildNames() { return requiredChildNames; }

    /**
     * Returns explicitly supplied namespace-qualified required parent identities.
     *
     * @return immutable required-parent name list
     */
    public List<QualifiedName> getRequiredParentNames() { return requiredParentNames; }

    /**
     * Returns the structural child policy selected from schema and catalog metadata.
     *
     * @return child policy; {@link ChildPolicy#UNKNOWN} when no authoritative policy exists
     */
    public ChildPolicy getChildPolicy() { return childPolicy; }

    /**
     * Returns the provenance used to justify the selected child policy.
     *
     * @return child-policy provenance
     */
    public ChildPolicyProvenance getChildPolicyProvenance() { return childPolicyProvenance; }

    /**
     * Compares descriptor identity.
     *
     * <p>Identity consists only of id, namespace URI, local name and implementation
     * class name; schema and semantic metadata do not participate.
     *
     * @param other object to compare
     * @return {@code true} when the descriptor identity fields are equal
     */
    @Override
    public boolean equals(Object other) {
        if (!(other instanceof Stage1PluginDescriptor)) {
            return false;
        }
        Stage1PluginDescriptor that = (Stage1PluginDescriptor) other;
        return id.equals(that.id)
                && namespaceUri.equals(that.namespaceUri)
                && localName.equals(that.localName)
                && className.equals(that.className);
    }

    /**
     * Returns the hash code for the descriptor identity fields.
     *
     * @return hash code consistent with {@link #equals(Object)}
     */
    @Override
    public int hashCode() {
        return Objects.hash(id, namespaceUri, localName, className);
    }

    /**
     * Returns a compact identifier containing the plugin id and expanded element name.
     *
     * @return descriptor identifier in {@code id[{namespaceUri}localName]} form
     */
    @Override
    public String toString() {
        return id + "[" + "{" + namespaceUri + "}" + localName + "]";
    }

    private static List<String> stringList(Object value) {
        if (!(value instanceof List)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object item : (List<?>) value) {
            if (item != null) {
                out.add(String.valueOf(item));
            }
        }
        return out;
    }

    private static Boolean asBoolean(Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value == null) {
            return null;
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }

    /**
     * Immutable attribute constraint snapshot parsed from catalog schema extensions.
     *
     * <p>Absent type names default to {@code STRING}; absent allowed values become an
     * empty list. Numeric bounds and patterns remain optional.
     */
    public static final class AttributeDefinition {
        private final String name;
        private final String typeName;
        private final boolean required;
        private final List<String> allowedValues;
        private final Number minValue;
        private final Number maxValue;
        private final String pattern;

        /**
         * Creates an immutable attribute-definition snapshot.
         *
         * @param name attribute name; must not be {@code null}
         * @param typeName declared type name, defaulting to {@code STRING} when {@code null}
         * @param required whether the attribute is required
         * @param allowedValues allowed values, copied; {@code null} becomes an empty list
         * @param minValue optional inclusive minimum value
         * @param maxValue optional inclusive maximum value
         * @param pattern optional validation pattern; an empty pattern is retained as supplied
         * @throws NullPointerException if {@code name} is {@code null}
         */
        public AttributeDefinition(String name, String typeName, boolean required,
                List<String> allowedValues, Number minValue, Number maxValue, String pattern) {
            this.name = Objects.requireNonNull(name, "name");
            this.typeName = typeName == null ? "STRING" : typeName;
            this.required = required;
            this.allowedValues = allowedValues == null ? List.of() : List.copyOf(allowedValues);
            this.minValue = minValue;
            this.maxValue = maxValue;
            this.pattern = pattern;
        }

        @SuppressWarnings("unchecked")
        static AttributeDefinition fromMap(Map<String, Object> map) {
            String name = String.valueOf(map.getOrDefault("name", ""));
            String typeName = map.get("type") != null ? String.valueOf(map.get("type")) : "STRING";
            boolean required = Boolean.TRUE.equals(map.get("required"))
                    || "true".equalsIgnoreCase(String.valueOf(map.get("required")));
            List<String> allowed = stringList(map.get("allowedValues"));
            Number min = asNumber(map.get("minValue"));
            Number max = asNumber(map.get("maxValue"));
            String pattern = map.get("pattern") != null ? String.valueOf(map.get("pattern")) : null;
            if (pattern != null && pattern.isEmpty()) {
                pattern = null;
            }
            return new AttributeDefinition(name, typeName, required, allowed, min, max, pattern);
        }

        private static Number asNumber(Object value) {
            if (value instanceof Number) {
                return (Number) value;
            }
            if (value == null) {
                return null;
            }
            try {
                return Double.valueOf(String.valueOf(value));
            } catch (NumberFormatException ex) {
                return null;
            }
        }

        /**
         * Returns the attribute name.
         *
         * @return attribute name
         */
        public String getName() {
            return name;
        }

        /**
         * Returns the declared attribute type name.
         *
         * @return type name, defaulting to {@code STRING} when none was supplied
         */
        public String getTypeName() {
            return typeName;
        }

        /**
         * Reports whether the attribute is required.
         *
         * @return {@code true} when required
         */
        public boolean isRequired() {
            return required;
        }

        /**
         * Returns the enumerated values accepted by this attribute definition.
         *
         * @return immutable allowed-value list, empty when unrestricted or unspecified
         */
        public List<String> getAllowedValues() {
            return allowedValues;
        }

        /**
         * Returns the optional minimum numeric constraint.
         *
         * @return minimum value, or empty when no valid minimum was supplied
         */
        public Optional<Number> getMinValue() {
            return Optional.ofNullable(minValue);
        }

        /**
         * Returns the optional maximum numeric constraint.
         *
         * @return maximum value, or empty when no valid maximum was supplied
         */
        public Optional<Number> getMaxValue() {
            return Optional.ofNullable(maxValue);
        }

        /**
         * Returns the optional validation pattern.
         *
         * @return pattern, or empty when no non-empty pattern was supplied
         */
        public Optional<String> getPattern() {
            return Optional.ofNullable(pattern);
        }
    }

    /**
     * Mutable builder for an immutable {@link Stage1PluginDescriptor}.
     *
     * <p>Unset collections default to empty, namespace defaults to the empty string,
     * optional flags default to empty, and child policy defaults to
     * {@link ChildPolicy#UNKNOWN} with {@link ChildPolicyProvenance#MISSING_METADATA}.
     * Validation of policy/provenance combinations occurs when {@link #build()} is called.
     */
    public static final class Builder {
        private String id;
        private String namespaceUri = "";
        private String localName;
        private String className;
        private boolean reliableSchema;
        private List<String> requiredAttributes = List.of();
        private List<String> optionalAttributes = List.of();
        private List<AttributeDefinition> attributeDefinitions = List.of();
        private List<String> allowedSubElements = List.of();
        private List<String> requiredSubElements = List.of();
        private Optional<Boolean> allowsBody = Optional.empty();
        private Optional<Boolean> canAppearAtRoot = Optional.empty();
        private List<String> requiredParents = List.of();
        private List<QualifiedName> allowedChildNames = List.of();
        private List<QualifiedName> requiredChildNames = List.of();
        private List<QualifiedName> requiredParentNames = List.of();
        private ChildPolicy childPolicy = ChildPolicy.UNKNOWN;
        private ChildPolicyProvenance childPolicyProvenance = ChildPolicyProvenance.MISSING_METADATA;

        private Builder() {
        }

        /**
         * Sets the catalog descriptor identifier.
         *
         * @param id stable descriptor identifier
         * @return this builder
         */
        public Builder id(String id) {
            this.id = id;
            return this;
        }

        /**
         * Sets the element namespace URI; {@code null} is normalized to the empty string.
         *
         * @param namespaceUri namespace URI
         * @return this builder
         */
        public Builder namespaceUri(String namespaceUri) {
            this.namespaceUri = namespaceUri;
            return this;
        }

        /**
         * Sets the XML element local name.
         *
         * @param localName element local name; required when building
         * @return this builder
         */
        public Builder localName(String localName) {
            this.localName = localName;
            return this;
        }

        /**
         * Sets the fully qualified implementation class name.
         *
         * @param className implementation class name; required when building
         * @return this builder
         */
        public Builder className(String className) {
            this.className = className;
            return this;
        }

        /**
         * Sets whether the catalog supplied a reliable schema extension.
         *
         * @param reliableSchema {@code true} when schema metadata is authoritative
         * @return this builder
         */
        public Builder reliableSchema(boolean reliableSchema) {
            this.reliableSchema = reliableSchema;
            return this;
        }

        /**
         * Sets required attribute names; {@code null} is normalized to an empty list.
         *
         * @param requiredAttributes required attribute names
         * @return this builder
         */
        public Builder requiredAttributes(List<String> requiredAttributes) {
            this.requiredAttributes = requiredAttributes == null ? List.of() : requiredAttributes;
            return this;
        }

        /**
         * Sets optional attribute names; {@code null} is normalized to an empty list.
         *
         * @param optionalAttributes optional attribute names
         * @return this builder
         */
        public Builder optionalAttributes(List<String> optionalAttributes) {
            this.optionalAttributes = optionalAttributes == null ? List.of() : optionalAttributes;
            return this;
        }

        /**
         * Sets parsed attribute definitions; {@code null} is normalized to an empty list.
         *
         * @param attributeDefinitions attribute constraint snapshots
         * @return this builder
         */
        public Builder attributeDefinitions(List<AttributeDefinition> attributeDefinitions) {
            this.attributeDefinitions = attributeDefinitions == null ? List.of() : attributeDefinitions;
            return this;
        }

        /**
         * Sets legacy namespace-unaware allowed child local names.
         *
         * <p>When this list is non-empty and no child policy has been selected,
         * the builder selects {@link ChildPolicy#ALLOW_LIST} with
         * {@link ChildPolicyProvenance#SCHEMA_ALLOW_LIST}.
         *
         * @param allowedSubElements allowed child local names
         * @return this builder
         */
        public Builder allowedSubElements(List<String> allowedSubElements) {
            this.allowedSubElements = allowedSubElements == null ? List.of() : allowedSubElements;
            if (!this.allowedSubElements.isEmpty()
                    && this.childPolicy == ChildPolicy.UNKNOWN
                    && this.childPolicyProvenance == ChildPolicyProvenance.MISSING_METADATA) {
                this.childPolicy = ChildPolicy.ALLOW_LIST;
                this.childPolicyProvenance = ChildPolicyProvenance.SCHEMA_ALLOW_LIST;
            }
            return this;
        }

        /**
         * Sets legacy namespace-unaware required child local names.
         *
         * @param requiredSubElements required child local names
         * @return this builder
         */
        public Builder requiredSubElements(List<String> requiredSubElements) {
            this.requiredSubElements = requiredSubElements == null ? List.of() : requiredSubElements;
            return this;
        }

        /**
         * Sets whether the plugin schema permits body content.
         *
         * @param allowsBody body-content flag; {@code null} represents unknown
         * @return this builder
         */
        public Builder allowsBody(Boolean allowsBody) {
            this.allowsBody = allowsBody == null ? Optional.empty() : Optional.of(allowsBody);
            return this;
        }

        /**
         * Sets whether catalog semantics or schema permit this plugin at the root.
         *
         * @param canAppearAtRoot root-placement flag; {@code null} represents unknown
         * @return this builder
         */
        public Builder canAppearAtRoot(Boolean canAppearAtRoot) {
            this.canAppearAtRoot = canAppearAtRoot == null ? Optional.empty() : Optional.of(canAppearAtRoot);
            return this;
        }

        /**
         * Sets legacy namespace-unaware required parent local names.
         *
         * @param requiredParents required parent local names
         * @return this builder
         */
        public Builder requiredParents(List<String> requiredParents) {
            this.requiredParents = requiredParents == null ? List.of() : requiredParents;
            return this;
        }

        /**
         * Sets namespace-qualified allowed child identities.
         *
         * @param names exact allowed child names; {@code null} becomes empty
         * @return this builder
         */
        public Builder allowedChildNames(List<QualifiedName> names) {
            this.allowedChildNames = names == null ? List.of() : List.copyOf(names);
            return this;
        }

        /**
         * Sets namespace-qualified required child identities.
         *
         * @param names exact required child names; {@code null} becomes empty
         * @return this builder
         */
        public Builder requiredChildNames(List<QualifiedName> names) {
            this.requiredChildNames = names == null ? List.of() : List.copyOf(names);
            return this;
        }

        /**
         * Sets namespace-qualified required parent identities.
         *
         * @param names exact required parent names; {@code null} becomes empty
         * @return this builder
         */
        public Builder requiredParentNames(List<QualifiedName> names) {
            this.requiredParentNames = names == null ? List.of() : List.copyOf(names);
            return this;
        }

        /**
         * Sets the child policy and the metadata provenance that justifies it.
         *
         * <p>The descriptor constructor rejects {@code ANY_CHILD} unless provenance
         * is {@code EXPLICIT_VISUAL_METADATA}, and rejects {@code FORBID_CHILDREN}
         * unless provenance is {@code EXPLICIT_CLOSED_POLICY}.
         *
         * @param policy structural child policy
         * @param provenance source of authority for the policy
         * @return this builder
         * @throws NullPointerException if either argument is {@code null}
         */
        public Builder childPolicy(ChildPolicy policy, ChildPolicyProvenance provenance) {
            this.childPolicy = Objects.requireNonNull(policy, "policy");
            this.childPolicyProvenance = Objects.requireNonNull(provenance, "provenance");
            return this;
        }

        /**
         * Builds and validates an immutable descriptor snapshot.
         *
         * @return immutable Stage-1 descriptor
         * @throws NullPointerException if required identity fields or policy values are missing
         * @throws IllegalArgumentException if the child policy/provenance combination is invalid
         */
        public Stage1PluginDescriptor build() {
            return new Stage1PluginDescriptor(this);
        }
    }
}
