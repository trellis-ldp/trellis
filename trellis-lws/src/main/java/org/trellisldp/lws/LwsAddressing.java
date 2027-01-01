/*
 * Copyright (c) Aaron Coburn and individual contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.trellisldp.lws;

import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.http.HttpConstants.ACL;
import static org.trellisldp.http.HttpConstants.CONFIG_HTTP_EXTENSION_GRAPHS;
import static org.trellisldp.http.HttpConstants.DESCRIPTION;
import static org.trellisldp.http.HttpConstants.TIMEMAP;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Startup;
import jakarta.ws.rs.core.UriInfo;

import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.apache.jena.graph.Node;
import org.eclipse.microprofile.config.Config;
import org.trellisldp.http.ResourceAddressing;
import org.trellisldp.http.TrellisExtensions;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.Trellis;

/**
 * Builds and reads the URLs of the LWS protocol.
 *
 * <p>A server has one storage at the base URL, or many storages at {@code {tenant}/}, where the tenant is a UUID. The
 * storage description is at the URL of the storage, and the root container is directly under it, at {@code {root}/}.
 * Every other resource is at {@code {root}/{uuid}}, whether it is a container or not. Of these resources, only the root
 * container ends with a slash. The auxiliary resources of a resource use reserved names after its path, such as
 * {@code {root}/{uuid}/linkset}, or {@code {root}/linkset} for the root container.
 *
 * <p>The status of a background operation is next to the root container, at {@code operations/{uuid}}.
 */
@ApplicationScoped
public class LwsAddressing implements ResourceAddressing {

    /** The configuration key for the name of the root container in URLs, or 'storage' by default. */
    public static final String CONFIG_LWS_ROOT_NAME = "trellis.lws.root-name";

    /** The configuration key for the number of storages: 'single' for one, which is the default, or 'multi'. */
    public static final String CONFIG_LWS_TENANCY = "trellis.lws.tenancy";

    /** Whether a server has one storage or one for each tenant. */
    enum Tenancy { SINGLE, MULTI }

    static final String DEFAULT_ROOT_NAME = "storage";

    static final String LINKSET = "linkset";
    static final String VERSIONS = "versions";
    static final String PAGES = "pages";

    private static final String INVALID_VALUE = "Invalid value in ";
    private static final String SLASH = "/";
    private static final String OPERATIONS = "operations";
    private static final String WELL_KNOWN = ".well-known";
    private static final Set<String> RESERVED = Set.of(ACL, DESCRIPTION, LINKSET, PAGES, TIMEMAP, VERSIONS);

    // Each resource has exactly one URL, so other spellings of the same UUID or number are not recognized
    private static final Pattern UUID_PATTERN = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    private static final Pattern VERSION_PATTERN = Pattern.compile("0|[1-9][0-9]{0,11}");

    // Names that can be used in a URL path without encoding, except for "." and ".."
    private static final Pattern NAME_PATTERN = Pattern.compile("(?!\\.{1,2}$)[A-Za-z0-9._~-]+");

    // The graphs that the server uses itself. Mapping a name to one of them would expose or hide server data.
    private static final Set<Node> INTERNAL_GRAPHS = Set.of(Trellis.PreferAccessControl, Trellis.PreferAudit,
            Trellis.PreferServerManaged, Trellis.PreferUserManaged, LDP.PreferContainment, LDP.PreferMembership);

    private final Tenancy tenancy;
    private final String rootPath;
    private final Map<String, Node> extensions;

    /**
     * Create the addressing from the configuration.
     *
     * @throws IllegalArgumentException if a setting has an invalid value
     */
    public LwsAddressing() {
        this(getConfig());
    }

    LwsAddressing(final Config config) {
        this(config.getOptionalValue(CONFIG_LWS_TENANCY, String.class).map(LwsAddressing::readTenancy)
                .orElse(Tenancy.SINGLE),
                config.getOptionalValue(CONFIG_LWS_ROOT_NAME, String.class).orElse(DEFAULT_ROOT_NAME),
                config.getOptionalValue(CONFIG_HTTP_EXTENSION_GRAPHS, String.class)
                .map(TrellisExtensions::buildExtensionMap).orElseGet(Map::of));
    }

    LwsAddressing(final Tenancy tenancy, final String rootName, final Map<String, Node> extensions) {
        checkRootName(rootName);
        this.tenancy = tenancy;
        this.rootPath = rootName + SLASH;
        extensions.forEach(LwsAddressing::checkExtension);
        this.extensions = Map.copyOf(extensions);
    }

    /**
     * Create this bean at startup, so that an invalid setting stops the application.
     *
     * @param event the startup event
     */
    void onStartup(@Observes final Startup event) {
        // The constructor checks the configuration
    }

    /**
     * Read a URL path.
     *
     * @param path the URL path, relative to the base URL and still percent-encoded, with or without a leading slash
     * @return the parts of the path, or empty if no resource can have this path
     */
    public Optional<LwsPath> parse(final String path) {
        final String relative = path.startsWith(SLASH) ? path.substring(1) : path;
        if (tenancy == Tenancy.MULTI && isUuid(relative)) {
            final String storage = relative + SLASH;
            return Optional.of(new LwsPath(storage, storage + rootPath, LwsPath.Type.STORAGE_REDIRECT,
                        Optional.empty()));
        }
        return findStorage(relative).flatMap(storage -> parse(storage, relative.substring(storage.length())));
    }

    /**
     * Read the path of a request.
     *
     * <p>Each resource has exactly one URL, so this uses the path as the client sent it. A path that only matches after
     * decoding does not refer to a resource.
     *
     * @param uriInfo the URI information of the request
     * @return the parts of the path, or empty if no resource can have this path
     */
    Optional<LwsPath> parse(final UriInfo uriInfo) {
        final String basePath = uriInfo.getBaseUri().getRawPath();
        final String path = uriInfo.getRequestUri().getRawPath();
        return parse(path.startsWith(basePath) ? path.substring(basePath.length()) : path);
    }

    /**
     * Get the storage that a path belongs to. Neither the storage nor the resource has to exist.
     *
     * @param path the URL path, relative to the base URL and still percent-encoded, without a leading slash
     * @return the path of the storage, or empty if the path is not in a storage
     */
    Optional<String> getStorage(final String path) {
        return tenancy == Tenancy.MULTI && isUuid(path) ? Optional.of(path + SLASH) : findStorage(path);
    }

    private Optional<LwsPath> parse(final String storage, final String relative) {
        final String root = storage + rootPath;
        if (relative.isEmpty()) {
            return Optional.of(new LwsPath(storage, root, LwsPath.Type.STORAGE, Optional.empty()));
        }
        if (relative.startsWith(OPERATIONS + SLASH)) {
            return Optional.of(relative.substring(OPERATIONS.length() + 1)).filter(LwsAddressing::isUuid)
                .map(id -> new LwsPath(storage, storage + relative, LwsPath.Type.OPERATION, Optional.of(id)));
        }
        if (!relative.startsWith(rootPath)) {
            return Optional.empty();
        }
        final String name = relative.substring(rootPath.length());
        if (name.isEmpty()) {
            return Optional.of(new LwsPath(storage, root, LwsPath.Type.RESOURCE, Optional.empty()));
        }
        final int slash = name.indexOf(SLASH);
        final String first = slash < 0 ? name : name.substring(0, slash);
        if (!isUuid(first)) {
            return parseAuxiliary(storage, root, name);
        }
        final String resource = root + first;
        if (slash < 0) {
            return Optional.of(new LwsPath(storage, resource, LwsPath.Type.RESOURCE, Optional.empty()));
        }
        return parseAuxiliary(storage, resource, name.substring(slash + 1));
    }

    /**
     * Check whether the server has one storage for each tenant.
     *
     * @return true if there can be many storages, or false if the only storage is at the base URL
     */
    public boolean isMultiTenant() {
        return tenancy == Tenancy.MULTI;
    }

    /**
     * Get the path of the root container.
     *
     * @return the path in the storage, with a trailing slash but without a leading slash
     */
    public String getRootPath() {
        return rootPath;
    }

    /**
     * Check whether the resource of a path is the root container of its storage.
     *
     * @param path the path
     * @return true if the resource is a root container
     */
    boolean isRoot(final LwsPath path) {
        return path.resource().equals(path.storage() + rootPath);
    }

    /**
     * Get the URL of the root container.
     *
     * @param storageUrl the URL of the storage
     * @return the URL of the root container
     */
    public String getRootUrl(final String storageUrl) {
        return append(storageUrl, rootPath);
    }

    /**
     * Get the URL of a resource below the root container.
     *
     * @param storageUrl the URL of the storage
     * @param id the ID of the resource
     * @return the URL of the resource
     */
    public String getResourceUrl(final String storageUrl, final UUID id) {
        return getRootUrl(storageUrl) + id;
    }

    /**
     * Get the URL of the description of a resource.
     *
     * @param identifier the URL of the resource
     * @return the URL of the description
     */
    public String getDescriptionUrl(final String identifier) {
        return append(identifier, DESCRIPTION);
    }

    /**
     * Get the URL of the linkset of a resource.
     *
     * @param identifier the URL of the resource
     * @return the URL of the linkset
     */
    public String getLinksetUrl(final String identifier) {
        return append(identifier, LINKSET);
    }

    /**
     * Get the URL of one page of a container listing.
     *
     * @param identifier the URL of the container
     * @param cursor the ID of the last member of the previous page
     * @return the URL of the page
     */
    public String getPageUrl(final String identifier, final UUID cursor) {
        return append(identifier, PAGES + SLASH + cursor);
    }

    /**
     * Get the URL of the status of a background operation.
     *
     * @param storageUrl the URL of the storage
     * @param id the ID of the operation
     * @return the URL of the status
     */
    public String getOperationUrl(final String storageUrl, final UUID id) {
        return append(storageUrl, OPERATIONS + SLASH + id);
    }

    /**
     * Check whether a resource is in the storage of a path.
     *
     * @param identifier the identifier of the resource
     * @param path a path in the storage
     * @return true if the resource is in the same storage
     */
    boolean isInStorage(final Node identifier, final LwsPath path) {
        return identifier.getURI().startsWith(TRELLIS_DATA_PREFIX + path.storage() + rootPath);
    }

    /**
     * Get the URL of an extension graph of a resource.
     *
     * @param identifier the URL of the resource
     * @param name the name of a configured extension graph
     * @return the URL of the extension graph
     * @throws IllegalArgumentException if there is no extension graph with this name
     */
    public String getExtensionUrl(final String identifier, final String name) {
        if (!extensions.containsKey(name)) {
            throw new IllegalArgumentException("Unknown extension graph: " + name);
        }
        return append(identifier, name);
    }

    /**
     * Get an extension graph.
     *
     * @param name the name of the extension graph
     * @return the graph name, or empty if there is no extension graph with this name
     */
    public Optional<Node> getExtensionGraph(final String name) {
        return Optional.ofNullable(extensions.get(name));
    }

    /**
     * Correct an identifier from the storage layer.
     *
     * <p>The storage layer can add a slash to the identifier of a container, as LDP does. In LWS, only the root
     * container ends with a slash.
     *
     * @param node an identifier
     * @return the identifier that corresponds to the URL of the resource
     */
    Node toLwsIdentifier(final Node node) {
        if (!node.isURI() || !node.getURI().startsWith(TRELLIS_DATA_PREFIX)) {
            return node;
        }
        final String uri = node.getURI();
        final Optional<String> storage = findStorage(uri.substring(TRELLIS_DATA_PREFIX.length()));
        if (storage.isEmpty()) {
            return node;
        }
        final String root = TRELLIS_DATA_PREFIX + storage.get() + rootPath;
        if (root.equals(uri + SLASH)) {
            return createIRI(root);
        }
        if (uri.startsWith(root) && uri.endsWith(SLASH) && !root.equals(uri)) {
            return createIRI(uri.substring(0, uri.length() - 1));
        }
        return node;
    }

    @Override
    public String getTimemapUrl(final String identifier) {
        return append(identifier, TIMEMAP);
    }

    @Override
    public String getVersionUrl(final String identifier, final Instant time) {
        return append(identifier, VERSIONS + SLASH + time.getEpochSecond());
    }

    @Override
    public boolean isAclRequest(final UriInfo uriInfo) {
        return false;
    }

    @Override
    public boolean hasOwnAccessRules(final UriInfo uriInfo) {
        return parse(uriInfo).filter(path -> path.type() == LwsPath.Type.OPERATION).isPresent();
    }

    @Override
    public Optional<URI> getAclUrl(final String path) {
        return Optional.empty();
    }

    /**
     * Find the path of the storage that a path starts with. The storage may not exist.
     */
    private Optional<String> findStorage(final String path) {
        if (tenancy == Tenancy.SINGLE) {
            return Optional.of("");
        }
        final int slash = path.indexOf(SLASH);
        return slash >= 0 && isUuid(path.substring(0, slash)) ? Optional.of(path.substring(0, slash + 1))
            : Optional.empty();
    }

    private Optional<LwsPath> parseAuxiliary(final String storage, final String resource, final String name) {
        final int slash = name.indexOf(SLASH);
        if (slash >= 0) {
            final String value = name.substring(slash + 1);
            return switch (name.substring(0, slash)) {
                case VERSIONS -> Optional.of(value).filter(v -> VERSION_PATTERN.matcher(v).matches())
                    .map(v -> new LwsPath(storage, resource, LwsPath.Type.VERSION, Optional.of(v)));
                case PAGES -> Optional.of(value).filter(LwsAddressing::isUuid)
                    .map(v -> new LwsPath(storage, resource, LwsPath.Type.PAGE, Optional.of(v)));
                default -> Optional.empty();
            };
        }
        return switch (name) {
            case DESCRIPTION -> Optional.of(new LwsPath(storage, resource, LwsPath.Type.DESCRIPTION, Optional.empty()));
            case LINKSET -> Optional.of(new LwsPath(storage, resource, LwsPath.Type.LINKSET, Optional.empty()));
            case TIMEMAP -> Optional.of(new LwsPath(storage, resource, LwsPath.Type.TIMEMAP, Optional.empty()));
            default -> Optional.of(name).filter(extensions::containsKey)
                .map(ext -> new LwsPath(storage, resource, LwsPath.Type.EXTENSION, Optional.of(ext)));
        };
    }

    private static Tenancy readTenancy(final String value) {
        return switch (value) {
            case "single" -> Tenancy.SINGLE;
            case "multi" -> Tenancy.MULTI;
            default -> throw new IllegalArgumentException(INVALID_VALUE + CONFIG_LWS_TENANCY + ": '" + value
                    + "' is not 'single' or 'multi'");
        };
    }

    private static void checkRootName(final String name) {
        // The server metadata is always under the .well-known path (RFC 8615)
        // The status of an operation is next to the root container
        if (Set.of(WELL_KNOWN, OPERATIONS).contains(name) || !NAME_PATTERN.matcher(name).matches()) {
            throw new IllegalArgumentException(INVALID_VALUE + CONFIG_LWS_ROOT_NAME + ": the name '" + name
                    + "' is reserved or cannot be used in a URL");
        }
    }

    private static void checkExtension(final String name, final Node graph) {
        if (RESERVED.contains(name)) {
            throw new IllegalArgumentException(INVALID_VALUE + CONFIG_HTTP_EXTENSION_GRAPHS + ": the name '"
                    + name + "' is reserved");
        }
        // Under the root container, a UUID is the name of a resource
        if (isUuid(name) || !NAME_PATTERN.matcher(name).matches()) {
            throw new IllegalArgumentException(INVALID_VALUE + CONFIG_HTTP_EXTENSION_GRAPHS + ": the name '"
                    + name + "' cannot be used in a URL");
        }
        if (INTERNAL_GRAPHS.contains(graph)) {
            throw new IllegalArgumentException(INVALID_VALUE + CONFIG_HTTP_EXTENSION_GRAPHS + ": the graph of '"
                    + name + "' is used by the server");
        }
    }

    private static boolean isUuid(final String value) {
        return UUID_PATTERN.matcher(value).matches();
    }

    private static String append(final String url, final String path) {
        return url.endsWith(SLASH) ? url + path : url + SLASH + path;
    }
}
