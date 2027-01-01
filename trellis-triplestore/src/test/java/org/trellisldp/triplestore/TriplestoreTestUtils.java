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
package org.trellisldp.triplestore;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.util.function.Consumer;

import org.apache.jena.query.Query;
import org.apache.jena.query.QueryFactory;
import org.apache.jena.query.QuerySolution;
import org.apache.jena.rdfconnection.RDFConnection;
import org.apache.jena.update.UpdateFactory;
import org.apache.jena.update.UpdateRequest;

/**
 * Triplestore test utilities.
 */
final class TriplestoreTestUtils {

    /* A remote triplestore receives each request as text. */
    static RDFConnection asRemote(final RDFConnection local) {
        final RDFConnection connection = mock(RDFConnection.class);
        doAnswer(inv -> {
            local.update(UpdateFactory.create(inv.getArgument(0, UpdateRequest.class).toString()));
            return null;
        }).when(connection).update(any(UpdateRequest.class));
        doAnswer(inv -> {
            final Consumer<QuerySolution> consumer = inv.getArgument(1);
            local.querySelect(QueryFactory.create(inv.getArgument(0, Query.class).toString()), consumer);
            return null;
        }).when(connection).querySelect(any(Query.class), any());
        return connection;
    }

    private TriplestoreTestUtils() {
        // prevent instantiation
    }
}
