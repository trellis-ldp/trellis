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
package org.trellisldp.access;

import static java.util.stream.Collectors.toUnmodifiableSet;
import static org.eclipse.microprofile.config.ConfigProvider.getConfig;
import static org.slf4j.LoggerFactory.getLogger;
import static org.trellisldp.api.StorageAccess.ANY_APPLICATION;

import jakarta.enterprise.context.ApplicationScoped;

import java.net.URI;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.apache.jena.graph.Node;
import org.slf4j.Logger;
import org.trellisldp.api.AccessAction;
import org.trellisldp.api.AccessPermission;
import org.trellisldp.api.Session;
import org.trellisldp.api.StorageAccess;
import org.trellisldp.vocabulary.Trellis;

/**
 * Decides whether a request is allowed.
 *
 * <p>Nothing is allowed by default. A request needs either full access or a permission from an access grant.
 */
@ApplicationScoped
public class AccessEvaluator {

    /**
     * The configuration key for the client identifiers of the applications through which an administrator has full
     * access to every storage.
     *
     * <p>Multiple values should be separated with commas. The value {@code *} trusts every application.
     */
    public static final String CONFIG_AUTH_ADMIN_APPLICATIONS = "trellis.auth.admin-applications";

    private static final Logger LOGGER = getLogger(AccessEvaluator.class);

    private final Set<String> adminApplications;

    /**
     * Create an evaluator from the configuration.
     */
    public AccessEvaluator() {
        this.adminApplications = getConfig().getOptionalValue(CONFIG_AUTH_ADMIN_APPLICATIONS, String[].class).stream()
            .flatMap(Stream::of).map(String::trim).filter(value -> !value.isEmpty()).collect(toUnmodifiableSet());
        if (adminApplications.contains(ANY_APPLICATION)) {
            LOGGER.warn("Administrators have full access through any application, because {} includes *",
                    CONFIG_AUTH_ADMIN_APPLICATIONS);
        }
    }

    /**
     * Decide whether a request is allowed.
     *
     * @param session the session
     * @param storage the access settings of the storage that the resource is in
     * @param required the access that the request needs
     * @param permissions finds the permissions that apply to the resource and to the {@link #getUser user}, which
     *     is used only if the request does not have full access
     * @return the decision
     */
    public AccessDecision evaluate(final Session session, final StorageAccess storage, final RequiredAccess required,
            final Supplier<? extends Collection<AccessPermission>> permissions) {
        if (hasFullAccess(session, storage)) {
            return AccessDecision.ALLOWED;
        }
        if (required.isFull()) {
            return AccessDecision.REFUSED;
        }
        final Collection<AccessPermission> candidates = permissions.get();
        final Set<URI> purposes = new HashSet<>();
        for (final AccessAction action : required.actions()) {
            final AccessDecision decision = evaluate(session, action, candidates);
            if (!decision.allowed()) {
                return decision;
            }
            purposes.addAll(decision.purposes());
        }
        return new AccessDecision(true, purposes);
    }

    /**
     * Check whether a request has full access to a storage.
     *
     * @param session the session
     * @param storage the access settings of the storage
     * @return true if a controller or an administrator uses an application that is trusted; false otherwise
     */
    public boolean hasFullAccess(final Session session, final StorageAccess storage) {
        final Node user = getUser(session);
        return session.getClientIdentifier().filter(client ->
                storage.controllers().contains(user) && isTrusted(client, user, storage.trustedApplications())
                || isAdministrator(session) && isTrusted(client, user, adminApplications)).isPresent();
    }

    /**
     * Get the user whose grants apply to a session.
     *
     * @param session the session
     * @return the agent, or for an administrator, the user who has that role
     */
    public static Node getUser(final Session session) {
        return isAdministrator(session) ? session.getDelegatedBy().orElseThrow() : session.getAgent();
    }

    private static boolean isAdministrator(final Session session) {
        // Without a user, the agent comes from the token and not from the role
        return Trellis.AdministratorAgent.equals(session.getAgent()) && session.getDelegatedBy().isPresent();
    }

    private static boolean isTrusted(final String client, final Node user, final Set<String> applications) {
        // An agent that is its own client does not use a separate application
        return applications.contains(ANY_APPLICATION) || applications.contains(client)
            || user.hasURI(client);
    }

    private static AccessDecision evaluate(final Session session, final AccessAction action,
            final Collection<AccessPermission> permissions) {
        final List<Set<URI>> purposes = permissions.stream()
            .filter(permission -> permission.actions().contains(action))
            .filter(permission -> ConstraintEvaluator.isSatisfied(permission.constraints(), session))
            .map(permission -> ConstraintEvaluator.getPurposes(permission.constraints()))
            .flatMap(Optional::stream).toList();
        if (purposes.isEmpty()) {
            return AccessDecision.REFUSED;
        }
        // One permission without a purpose is enough to use the data for any purpose
        if (purposes.stream().anyMatch(Set::isEmpty)) {
            return AccessDecision.ALLOWED;
        }
        return new AccessDecision(true, purposes.stream().flatMap(Set::stream).collect(toUnmodifiableSet()));
    }
}
