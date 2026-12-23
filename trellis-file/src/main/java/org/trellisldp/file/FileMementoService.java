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
package org.trellisldp.file;

import static java.time.temporal.ChronoUnit.SECONDS;
import static java.util.Collections.emptySortedSet;
import static java.util.Collections.unmodifiableSortedSet;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;

import java.io.File;
import java.nio.file.Path;
import java.time.Instant;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.slf4j.Logger;
import org.trellisldp.api.MementoService;
import org.trellisldp.api.Resource;

/**
 * A file-based versioning system.
 */
@ApplicationScoped
@Alternative
@Priority(1)
public class FileMementoService implements MementoService {

    /** The configuration key controlling the base filesystem path for memento storage. */
    public static final String CONFIG_FILE_MEMENTO_PATH = "trellis.file.memento-path";

    /** The configuration key controlling whether Memento versioning is enabled. */
    public static final String CONFIG_FILE_MEMENTO = "trellis.file.memento";

    /** The configuration key controlling the digest algorithm in use. */
    public static final String CONFIG_FILE_DIGEST_ALGORITHM = "trellis.file.digest-algorithm";

    /** The configuration key for controlling LDP type triples. */
    public static final String CONFIG_FILE_LDP_TYPE = "trellis.file.ldp-type";

    private static final String NQUADS_EXTENSION = ".nq";
    private static final Logger LOGGER = getLogger(FileMementoService.class);

    private File directory;

    @Inject
    @ConfigProperty(name = CONFIG_FILE_MEMENTO_PATH)
    String directoryPath;

    @Inject
    @ConfigProperty(name = CONFIG_FILE_DIGEST_ALGORITHM,
                    defaultValue = "SHA-256")
    String algorithm;

    @Inject
    @ConfigProperty(name = CONFIG_FILE_LDP_TYPE,
                    defaultValue = "true")
    boolean includeLdpType;

    @Inject
    @ConfigProperty(name = CONFIG_FILE_MEMENTO,
                    defaultValue = "true")
    boolean enabled;

    @PostConstruct
    void init() {
        if (enabled) {
            directory = new File(directoryPath);
            LOGGER.info("Storing Mementos as files at {}", directoryPath);
            if (!directory.exists()) {
                directory.mkdirs();
            }
        }
    }

    @Override
    public void put(final Resource resource) {
        put(resource, resource.getModified());
    }

    /**
     * Create a Memento from a resource at a particular time.
     * @param resource the resource
     * @param time the time to which the Memento corresponds
     */
    public void put(final Resource resource, final Instant time) {
        if (resource.getIdentifier() == null || time == null) {
            LOGGER.debug("Skipping memento for a resource without an identifier or modification time: {}", resource);
        } else if (enabled) {
            final File resourceDir = FileUtils.getResourceDirectory(directory, resource.getIdentifier(), algorithm);
            if (!resourceDir.exists()) {
                resourceDir.mkdirs();
            }
            FileUtils.writeMemento(resourceDir, resource, time.truncatedTo(SECONDS));
        }
    }

    @Override
    public Resource get(final Node identifier, final Instant time) {
        if (enabled) {
            final Instant mementoTime = time.truncatedTo(SECONDS);
            final File resourceDir = FileUtils.getResourceDirectory(directory, identifier, algorithm);
            final File file = FileUtils.getNquadsFile(resourceDir, mementoTime);
            if (file.exists()) {
                return load(identifier, file);
            }
            final SortedSet<Instant> allMementos = listMementos(identifier);
            if (allMementos.isEmpty()) {
                return MISSING_RESOURCE;
            }
            final SortedSet<Instant> possible = allMementos.headSet(mementoTime);
            if (possible.isEmpty()) {
                // In this case, the requested Memento is earlier than the set of all existing Mementos.
                // Based on RFC 7089, Section 4.5.3 https://tools.ietf.org/html/rfc7089#section-4.5.3
                // the first extant memento should therefore be returned.
                return load(identifier, FileUtils.getNquadsFile(resourceDir, allMementos.first()));
            }
            return load(identifier, FileUtils.getNquadsFile(resourceDir, possible.last()));
        }
        return MISSING_RESOURCE;
    }

    @Override
    public SortedSet<Instant> mementos(final Node identifier) {
        if (enabled) {
            return listMementos(identifier);
        }
        return emptySortedSet();
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Delete a memento at the given time.
     *
     * @param identifier the resource identifier
     * @param time the memento time
     */
    public void delete(final Node identifier, final Instant time) {
        if (enabled) {
            final File resourceDir = FileUtils.getResourceDirectory(directory, identifier, algorithm);
            final File file = FileUtils.getNquadsFile(resourceDir, time.truncatedTo(SECONDS));
            if (FileUtils.uncheckedDeleteIfExists(file.toPath())) {
                LOGGER.debug("Deleted Memento {} at {}", identifier, file);
            }
        }
    }

    private SortedSet<Instant> listMementos(final Node identifier) {
        final File resourceDir = FileUtils.getResourceDirectory(directory, identifier, algorithm);
        if (!resourceDir.exists()) {
            return emptySortedSet();
        }

        final SortedSet<Instant> instants = new TreeSet<>();
        try (final Stream<Path> files = FileUtils.uncheckedList(resourceDir.toPath())) {
            files.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(NQUADS_EXTENSION))
                .map(name -> name.substring(0, name.length() - NQUADS_EXTENSION.length()))
                .flatMap(FileMementoService::parseTime).forEach(instants::add);
        }

        return unmodifiableSortedSet(instants);
    }

    private Resource load(final Node identifier, final File file) {
        final FileResource resource = new FileResource(identifier, file, includeLdpType);
        if (resource.getModified() == null || resource.getInteractionModel() == null) {
            LOGGER.warn("Ignoring incomplete memento file {} for {}", file, identifier);
            return MISSING_RESOURCE;
        }
        return resource;
    }

    private static Stream<Instant> parseTime(final String seconds) {
        try {
            return Stream.of(Instant.ofEpochSecond(Long.parseLong(seconds)).truncatedTo(SECONDS));
        } catch (final NumberFormatException ex) {
            LOGGER.debug("Ignoring memento file with an invalid name: {}", seconds);
            return Stream.empty();
        }
    }
}
