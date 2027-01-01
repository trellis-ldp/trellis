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
package org.trellisldp.webac;

import static org.apache.jena.graph.NodeFactory.createURI;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Set;

import org.apache.jena.graph.Node;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.trellisldp.api.Session;
import org.trellisldp.http.HttpSession;
import org.trellisldp.vocabulary.ACL;

@ExtendWith(MockitoExtension.class)
class WebAcAuthorizationServiceTest {

    private static final Node RESOURCE = createURI("trellis:data/resource");

    private final Session session = new HttpSession(createURI("https://example.com/agent"));

    @Mock
    private WebAcService accessService;

    @AfterEach
    void cleanUp() {
        System.clearProperty(WebAcFilter.CONFIG_WEBAC_ENABED);
    }

    @Test
    void testCanDelete() {
        final WebAcAuthorizationService svc = new WebAcAuthorizationService();
        svc.accessService = accessService;
        when(accessService.getAccessModes(RESOURCE, session)).thenReturn(Set.of(ACL.Read, ACL.Write));
        assertTrue(svc.canDelete(RESOURCE, session), "Check an agent with write access");
        when(accessService.getAccessModes(RESOURCE, session)).thenReturn(Set.of(ACL.Read, ACL.Append, ACL.Control));
        assertFalse(svc.canDelete(RESOURCE, session), "Check an agent without write access");
    }

    @Test
    void testDisabled() {
        System.setProperty(WebAcFilter.CONFIG_WEBAC_ENABED, "false");
        final WebAcAuthorizationService svc = new WebAcAuthorizationService();
        svc.accessService = accessService;
        assertTrue(svc.canDelete(RESOURCE, session), "Check that there are no permission checks");
        verifyNoInteractions(accessService);
    }
}
