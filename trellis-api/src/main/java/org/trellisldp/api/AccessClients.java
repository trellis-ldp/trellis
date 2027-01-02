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
package org.trellisldp.api;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The client applications that can use a permission, which combines all of its {@code client} constraints.
 *
 * <p>This form can be stored and searched, so that a constraint has the same meaning in a query as in any other check.
 *
 * @param values the client identifiers
 * @param excluded whether the values are the clients that cannot use the permission, instead of those that can
 */
public record AccessClients(Set<String> values, boolean excluded) {

    /** The operand of the constraints that limit the client. */
    public static final String CLIENT = "client";

    /** Every client, including one that is not known. */
    public static final AccessClients ANY = new AccessClients(Set.of(), true);

    /** No client at all. */
    public static final AccessClients NONE = new AccessClients(Set.of(), false);

    /**
     * Create a set of clients.
     *
     * @throws NullPointerException if any value is null
     */
    public AccessClients {
        values = Set.copyOf(values);
    }

    /**
     * Find the clients that satisfy every {@code client} constraint. Other constraints are ignored.
     *
     * @param constraints the constraints of a permission
     * @return the clients, which are {@link #NONE} if a {@code client} constraint is not valid
     */
    public static AccessClients of(final List<AccessConstraint> constraints) {
        return constraints.stream().filter(constraint -> CLIENT.equals(constraint.leftOperand()))
            .map(AccessClients::of).reduce(ANY, AccessClients::and);
    }

    /**
     * Check a client.
     *
     * @param client the client identifier, or null if it is not known
     * @return true if the client can use the permission; false otherwise
     */
    public boolean matches(final String client) {
        if (client == null) {
            return equals(ANY);
        }
        return values.contains(client) != excluded;
    }

    private static AccessClients of(final AccessConstraint constraint) {
        final List<String> operand = constraint.rightOperand();
        final Set<String> clients = Set.copyOf(operand);
        if (clients.isEmpty()) {
            return NONE;
        }
        return switch (constraint.operator()) {
            case "eq" -> operand.size() == 1 ? new AccessClients(clients, false) : NONE;
            case "neq" -> operand.size() == 1 ? new AccessClients(clients, true) : NONE;
            case "isAnyOf" -> new AccessClients(clients, false);
            // A request has only one client
            case "isAllOf" -> clients.size() == 1 ? new AccessClients(clients, false) : NONE;
            case "isNoneOf" -> new AccessClients(clients, true);
            default -> NONE;
        };
    }

    private AccessClients and(final AccessClients other) {
        if (excluded && !other.excluded) {
            return other.and(this);
        }
        final Set<String> clients = new HashSet<>(values);
        if (excluded) {
            clients.addAll(other.values);
        } else if (other.excluded) {
            clients.removeAll(other.values);
        } else {
            clients.retainAll(other.values);
        }
        return new AccessClients(clients, excluded);
    }
}
