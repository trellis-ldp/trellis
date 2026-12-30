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

import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.TrellisUtils.buildTrellisIdentifier;
import static org.trellisldp.api.TrellisUtils.createIRI;
import static org.trellisldp.http.impl.HttpUtils.exists;
import static org.trellisldp.vocabulary.Trellis.PreferAccessControl;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Startup;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Set;

import org.apache.jena.graph.Node;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.DatasetGraphFactory;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.slf4j.Logger;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.ResourceService;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.LDP;

/**
 * Creates the root container when the application starts, if it does not exist. If there is a storage for each tenant,
 * then this does nothing.
 *
 * <p>The root container has a fixed ACL that every resource inherits. Clients cannot read or change it. It lets
 * everyone read and write, so it is only for development: access grants will replace it.
 */
@ApplicationScoped
public class RootContainerInitializer {

    private static final Logger LOGGER = getLogger(RootContainerInitializer.class);

    @Inject
    ResourceService resourceService;

    @Inject
    LwsAddressing addressing;

    /**
     * Create the root container, if it does not exist. A storage error stops the application.
     *
     * @param event the startup event
     */
    void onStartup(@Observes final Startup event) {
        if (addressing.isMultiTenant()) {
            return;
        }
        final Node root = buildTrellisIdentifier(addressing.getRootPath());
        if (exists(resourceService.get(root))) {
            return;
        }
        LOGGER.info("Creating the root container: {}", root);
        LOGGER.warn("Access grants are not implemented yet, so everyone can read and write every resource");
        final DatasetGraph dataset = DatasetGraphFactory.create();
        try {
            addAcl(dataset, root);
            resourceService.create(Metadata.builder(root).interactionModel(LDP.BasicContainer)
                    .metadataGraphNames(Set.of(PreferAccessControl)).build(), dataset);
        } finally {
            dataset.close();
        }
    }

    private static void addAcl(final DatasetGraph dataset, final Node root) {
        final Node auth = createIRI(root.getURI() + "#auth");
        // There is no Control mode, because a client cannot manage this ACL
        List.of(ACL.Read, ACL.Write, ACL.Append)
            .forEach(mode -> dataset.add(PreferAccessControl, auth, ACL.mode, mode));
        dataset.add(PreferAccessControl, auth, ACL.agentClass, FOAF.Agent.asNode());
        dataset.add(PreferAccessControl, auth, ACL.accessTo, root);
        dataset.add(PreferAccessControl, auth, ACL.default_, root);
    }
}
