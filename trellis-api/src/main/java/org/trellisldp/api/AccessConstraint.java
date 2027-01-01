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

import static java.util.Objects.requireNonNull;

import java.util.List;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * A condition that limits an {@link AccessPermission}.
 *
 * <p>The operands and operators are strings, so that a stored constraint that this version of the server does not know
 * is never lost. A permission with such a constraint does not allow anything.
 *
 * @param leftOperand the ODRL term for the value to check, such as {@code client}
 * @param operator the ODRL term for the comparison, such as {@code eq}
 * @param rightOperand the values to compare with
 */
public record AccessConstraint(String leftOperand, String operator, List<String> rightOperand) {

    // Ignoring part of a stored constraint could allow more than its author intended
    private static final ObjectMapper MAPPER = JsonMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .build();

    /**
     * Create a constraint.
     *
     * @throws NullPointerException if any value is null
     */
    public AccessConstraint {
        requireNonNull(leftOperand, "Left operand may not be null!");
        requireNonNull(operator, "Operator may not be null!");
        rightOperand = List.copyOf(rightOperand);
    }

    /**
     * Read constraints from JSON.
     *
     * @param json the JSON, as written by {@link #toJson}
     * @return the constraints
     * @throws IllegalArgumentException if the value is not a list of constraints
     */
    public static List<AccessConstraint> fromJson(final String json) {
        try {
            return List.of(MAPPER.readValue(json, AccessConstraint[].class));
        } catch (final JacksonException | NullPointerException ex) {
            throw new IllegalArgumentException("Invalid constraints: " + ex.getMessage(), ex);
        }
    }

    /**
     * Write constraints as JSON, so that they can be stored.
     *
     * @param constraints the constraints
     * @return the JSON
     */
    public static String toJson(final List<AccessConstraint> constraints) {
        return MAPPER.writeValueAsString(constraints);
    }
}
