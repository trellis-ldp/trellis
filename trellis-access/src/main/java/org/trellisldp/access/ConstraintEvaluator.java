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

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.trellisldp.api.AccessConstraint;
import org.trellisldp.api.Session;

/**
 * Evaluates the constraints of a permission.
 *
 * <p>Anything that is missing or unknown means that a constraint is not satisfied.
 */
final class ConstraintEvaluator {

    private static final String CLIENT = "client";
    private static final String DATE_TIME = "dateTime";
    private static final String PURPOSE = "purpose";

    private static final String EQ = "eq";
    private static final String NEQ = "neq";
    private static final String IS_ANY_OF = "isAnyOf";

    /**
     * Check every constraint except the purpose, which the server cannot enforce.
     *
     * @param constraints the constraints
     * @param session the session
     * @return true if all of the constraints are satisfied; false otherwise
     */
    static boolean isSatisfied(final List<AccessConstraint> constraints, final Session session) {
        return constraints.stream().allMatch(constraint -> switch (constraint.leftOperand()) {
            case CLIENT -> session.getClientIdentifier().filter(client -> checkClient(constraint, client)).isPresent();
            case DATE_TIME -> checkDateTime(constraint, session.getCreated());
            case PURPOSE -> true;
            default -> false;
        });
    }

    /**
     * Get the purposes for which an agent may use a permission.
     *
     * @param constraints the constraints
     * @return the purposes, which are an empty set if there is no limit, or an empty value if they are not valid
     */
    static Optional<Set<URI>> getPurposes(final List<AccessConstraint> constraints) {
        final List<AccessConstraint> purposes = constraints.stream()
            .filter(constraint -> PURPOSE.equals(constraint.leftOperand())).toList();
        if (purposes.isEmpty()) {
            return Optional.of(Set.of());
        }
        try {
            final Set<URI> allowed = parsePurposes(purposes.get(0));
            // The agent has to satisfy every constraint
            for (final AccessConstraint constraint : purposes) {
                allowed.retainAll(parsePurposes(constraint));
            }
            return Optional.of(allowed).filter(uris -> !uris.isEmpty());
        } catch (final URISyntaxException ex) {
            return Optional.empty();
        }
    }

    private static Set<URI> parsePurposes(final AccessConstraint constraint) throws URISyntaxException {
        final Set<URI> uris = new HashSet<>();
        if (IS_ANY_OF.equals(constraint.operator())
                || EQ.equals(constraint.operator()) && constraint.rightOperand().size() == 1) {
            for (final String value : constraint.rightOperand()) {
                uris.add(new URI(value));
            }
        }
        return uris;
    }

    private static boolean checkClient(final AccessConstraint constraint, final String client) {
        final List<String> values = constraint.rightOperand();
        if (values.isEmpty()) {
            return false;
        }
        return switch (constraint.operator()) {
            case EQ -> values.size() == 1 && values.contains(client);
            case NEQ -> values.size() == 1 && !values.contains(client);
            case IS_ANY_OF -> values.contains(client);
            case "isAllOf" -> values.stream().allMatch(client::equals);
            case "isNoneOf" -> !values.contains(client);
            default -> false;
        };
    }

    private static boolean checkDateTime(final AccessConstraint constraint, final Instant time) {
        if (constraint.rightOperand().size() != 1) {
            return false;
        }
        final int order;
        try {
            // A value without a time zone is not valid
            order = time.compareTo(OffsetDateTime.parse(constraint.rightOperand().get(0)).toInstant());
        } catch (final DateTimeParseException ex) {
            return false;
        }
        return switch (constraint.operator()) {
            case EQ -> order == 0;
            case NEQ -> order != 0;
            case "lt" -> order < 0;
            case "lteq" -> order <= 0;
            case "gt" -> order > 0;
            case "gteq" -> order >= 0;
            default -> false;
        };
    }

    private ConstraintEvaluator() {
        // prevent instantiation
    }
}
