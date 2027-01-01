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
package org.trellisldp.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.trellisldp.api.AccessDocument;
import org.trellisldp.api.AccessService;
import org.trellisldp.api.ResourceService;
import org.trellisldp.test.AccessServiceTests;

@DisabledOnOs(WINDOWS)
class DBAccessServiceTest implements AccessServiceTests {

    private final DataSource ds = DBTestUtils.setupDatabase();
    private final AccessService svc = buildAccessService();
    private final ResourceService resources = DBContainmentClosureTest.buildService(ds);

    @Override
    public AccessService getAccessService() {
        return svc;
    }

    @Override
    public ResourceService getResourceService() {
        return resources;
    }

    @Test
    void testRevokedGrantIsKept() {
        final AccessDocument grant = document(ROOT);
        svc.createGrant(grant, List.of(permission(AccessServiceTests.newAgent(), ROOT, true)));
        svc.revokeGrant(ROOT, grant.identifier());
        final String revoked = getRevoked(grant.identifier());
        assertNotNull(revoked, "Check that the time is recorded");
        svc.revokeGrant(ROOT, grant.identifier());
        assertEquals(revoked, getRevoked(grant.identifier()), "Check that the first time is kept");
    }

    /* This has one value only if the grant and its targets have the same time. */
    private String getRevoked(final UUID identifier) {
        final List<String> times = DBQueries.query(ds, """
                SELECT g.revoked FROM access_grant g JOIN access_permission p ON p.grant_id = g.id
                JOIN access_target t ON t.permission_id = p.id AND t.revoked = g.revoked WHERE g.id = ?""",
                rs -> rs.getString(1), identifier);
        assertEquals(1, times.size(), "Check the number of targets");
        return times.get(0);
    }

    private AccessService buildAccessService() {
        final DBAccessService service = new DBAccessService();
        service.ds = ds;
        return service;
    }
}
