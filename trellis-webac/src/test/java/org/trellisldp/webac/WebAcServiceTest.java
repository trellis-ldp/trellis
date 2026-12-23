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

import static java.util.Collections.singleton;
import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.apache.jena.graph.NodeFactory.createLiteralString;
import static org.apache.jena.graph.NodeFactory.createURI;
import static org.apache.jena.vocabulary.RDF.Nodes.type;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.MockitoAnnotations.openMocks;
import static org.trellisldp.api.Resource.SpecialResources.DELETED_RESOURCE;
import static org.trellisldp.api.Resource.SpecialResources.MISSING_RESOURCE;
import static org.trellisldp.api.TrellisUtils.TRELLIS_DATA_PREFIX;
import static org.trellisldp.vocabulary.Trellis.PreferAccessControl;
import static org.trellisldp.vocabulary.Trellis.PreferUserManaged;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.jena.graph.Graph;
import org.apache.jena.graph.Node;
import org.apache.jena.graph.Triple;
import org.apache.jena.sparql.core.DatasetGraph;
import org.apache.jena.sparql.core.Quad;
import org.apache.jena.sparql.vocabulary.FOAF;
import org.apache.jena.vocabulary.RDFS;
import org.apache.jena.vocabulary.VCARD4;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.trellisldp.api.Metadata;
import org.trellisldp.api.Resource;
import org.trellisldp.api.ResourceService;
import org.trellisldp.api.Session;
import org.trellisldp.api.TrellisRuntimeException;
import org.trellisldp.vocabulary.ACL;
import org.trellisldp.vocabulary.LDP;
import org.trellisldp.vocabulary.PROV;
import org.trellisldp.vocabulary.Trellis;

/**
 * Tests to verify the correctness of WebAC authorization decisions.
 */
class WebAcServiceTest {

    private static final Node memberIRI = createURI(TRELLIS_DATA_PREFIX + "member");
    private static final Node nonexistentIRI = createURI(TRELLIS_DATA_PREFIX + "parent/child/nonexistent");
    private static final Node resourceIRI = createURI(TRELLIS_DATA_PREFIX + "parent/child/resource");
    private static final Node childIRI = createURI(TRELLIS_DATA_PREFIX + "parent/child");
    private static final Node parentIRI = createURI(TRELLIS_DATA_PREFIX + "parent");
    private static final Node rootIRI = createURI(TRELLIS_DATA_PREFIX);

    private static final Node authIRI1 = createURI(TRELLIS_DATA_PREFIX + "acl/public/auth1");
    private static final Node authIRI2 = createURI(TRELLIS_DATA_PREFIX + "acl/public/auth2");
    private static final Node authIRI3 = createURI(TRELLIS_DATA_PREFIX + "acl/public/auth3");
    private static final Node authIRI4 = createURI(TRELLIS_DATA_PREFIX + "acl/public/auth4");
    private static final Node authIRI5 = createURI(TRELLIS_DATA_PREFIX + "acl/private/auth5");
    private static final Node authIRI6 = createURI(TRELLIS_DATA_PREFIX + "acl/private/auth6");
    private static final Node authIRI7 = createURI(TRELLIS_DATA_PREFIX + "acl/public/auth7");
    private static final Node authIRI8 = createURI(TRELLIS_DATA_PREFIX + "acl/private/auth8");

    private static final Node addisonIRI = createURI("info:user/addison");
    private static final Node acoburnIRI = createURI("info:user/acoburn");
    private static final Node agentIRI = createURI("info:user/agent");
    private static final Node browserIRI = createURI("info:user/browser");

    private static final Node groupIRI = createURI(TRELLIS_DATA_PREFIX + "group/test");
    private static final Node groupIRI2 = createURI(TRELLIS_DATA_PREFIX + "group/test/");

    private static final Set<Node> allModels = new HashSet<>();

    static {
        allModels.add(LDP.RDFSource);
        allModels.add(LDP.NonRDFSource);
        allModels.add(LDP.DirectContainer);
        allModels.add(LDP.IndirectContainer);
        allModels.add(LDP.BasicContainer);
        allModels.add(LDP.Container);
    }

    private WebAcService testService;

    @Mock
    private ResourceService mockResourceService;

    @Mock
    private Session mockSession;

    @Mock
    private Resource mockResource, mockChildResource, mockParentResource, mockRootResource, mockGroupResource,
            mockMemberResource;

    @BeforeEach
    void setUp() {
        openMocks(this);

        testService = new WebAcService();
        testService.resourceService = mockResourceService;
        testService.defaultAuthResourceLocation = WebAcService.DEFAULT_ACL_LOCATION;
        testService.checkMembershipResources = true;
        testService.initialize();

        setUpResourceService();

        setUpChildResource();
        setUpRootResource();
        setUpMemberResource();

        when(mockResource.hasMetadata(PreferAccessControl)).thenReturn(false);
        when(mockResource.getIdentifier()).thenReturn(resourceIRI);
        when(mockResource.getInteractionModel()).thenReturn(LDP.RDFSource);
        when(mockResource.getMembershipResource()).thenReturn(empty());

        when(mockParentResource.hasMetadata(PreferAccessControl)).thenReturn(false);
        when(mockParentResource.getIdentifier()).thenReturn(parentIRI);
        when(mockParentResource.getInteractionModel()).thenReturn(LDP.Container);
        when(mockParentResource.getMembershipResource()).thenReturn(empty());

        when(mockSession.getAgent()).thenReturn(agentIRI);
        when(mockSession.getDelegatedBy()).thenReturn(empty());
    }

    @AfterEach
    void cleanUp() {
        System.clearProperty(WebAcService.CONFIG_WEBAC_INITIALIZE_ROOT_ACL);
    }

    @Test
    void testDefaultResourceService() {
        assertDoesNotThrow(() -> new WebAcService());
    }

    @Test
    void testInitialize() {
        when(mockRootResource.hasMetadata(PreferAccessControl)).thenReturn(false);

        testService.initializeRoot = true;
        assertDoesNotThrow(() -> testService.initialize());
        verify(mockRootResource).stream(PreferUserManaged);
    }

    @Test
    void testInitializeError() {
        when(mockResourceService.get(any(Node.class))).thenThrow(new RuntimeException("Expected"));
        testService.initializeRoot = true;
        // A storage error during root ACL initialization is logged, not fatal
        assertDoesNotThrow(testService::initialize);
        verify(mockResourceService, never()).replace(any(Metadata.class), any(DatasetGraph.class));
    }

    @Test
    void testDontInitialize() {
        when(mockRootResource.hasMetadata(PreferAccessControl)).thenReturn(true);

        assertDoesNotThrow(() -> testService.initialize());
        verify(mockRootResource, never()).stream(PreferUserManaged);
    }

    @Test
    void testDontInitializeConfig() {
        System.setProperty(WebAcService.CONFIG_WEBAC_INITIALIZE_ROOT_ACL, "false");
        when(mockRootResource.hasMetadata(PreferAccessControl)).thenReturn(false);

        assertDoesNotThrow(() -> testService.initialize());
        verify(mockRootResource, never()).stream(PreferUserManaged);
    }

    @Test
    void testGetAuthorizationFromGraphError() {
        final Graph mockGraph = mock(Graph.class);
        final Node subject = createURI("https://example.com/Subject");
        when(mockGraph.stream()).thenAnswer(inv ->
                Stream.of(Triple.create(subject, RDFS.Nodes.label, createLiteralString("literal"))));
        when(mockGraph.stream(eq(subject), any(), any())).thenThrow(new RuntimeException("Expected"));
        assertThrows(TrellisRuntimeException.class, () ->
                WebAcService.getAuthorizationFromGraph(resourceIRI, mockGraph));
    }

    @Test
    void testAccessControlGraphError() {
        when(mockSession.getAgent()).thenReturn(acoburnIRI);
        when(mockResource.hasMetadata(PreferAccessControl)).thenReturn(true);
        when(mockResource.stream(PreferAccessControl)).thenThrow(new RuntimeException("Expected"));

        assertThrows(TrellisRuntimeException.class, () ->
                testService.getAuthorizedModes(resourceIRI, mockSession));
    }

    @Test
    void testMissingRootResource() {
        when(mockResourceService.get(rootIRI)).thenAnswer(inv -> MISSING_RESOURCE);
        when(mockSession.getAgent()).thenReturn(acoburnIRI);

        assertAll("Check readability for " + acoburnIRI,
                checkCannotRead(resourceIRI),
                checkCannotRead(childIRI),
                checkCannotRead(parentIRI),
                checkCannotRead(rootIRI));
    }

    @Test
    void testUseDefaultAcl() {
        when(mockRootResource.hasMetadata(PreferAccessControl)).thenReturn(false);
        when(mockSession.getAgent()).thenReturn(acoburnIRI);

        assertAll("Check readability for " + acoburnIRI,
                checkCannotRead(resourceIRI),
                checkCannotRead(childIRI),
                checkCanRead(parentIRI),
                checkCanRead(rootIRI));
    }

    @Test
    void testCanRead1() {
        when(mockResourceService.get(nonexistentIRI)).thenAnswer(inv -> DELETED_RESOURCE);
        when(mockSession.getAgent()).thenReturn(acoburnIRI);
        assertAll("Check readability for " + acoburnIRI,
                checkCannotRead(nonexistentIRI),
                checkCannotRead(resourceIRI),
                checkCannotRead(childIRI),
                checkCannotRead(parentIRI),
                checkCannotRead(rootIRI));
    }

    @Test
    void testCanRead2() {
        when(mockSession.getAgent()).thenReturn(addisonIRI);
        assertAll("Check user can read all resources", checkAllCanRead());
    }

    @Test
    void testCanRead3() {
        when(mockSession.getAgent()).thenReturn(agentIRI);
        assertAll("Check user can read all resources", checkAllCanRead());
    }

    @Test
    void testCanRead4() {
        when(mockSession.getAgent()).thenReturn(agentIRI);
        when(mockParentResource.getInteractionModel()).thenReturn(LDP.DirectContainer);
        when(mockResourceService.supportedInteractionModels()).thenReturn(singleton(LDP.DirectContainer));
        when(mockParentResource.getMembershipResource()).thenReturn(of(memberIRI));
        assertAll("Check user can read all resources", checkAllCanRead());
    }

    @Test
    void testCanRead5() {
        when(mockSession.getAgent()).thenReturn(addisonIRI);
        when(mockResourceService.supportedInteractionModels()).thenReturn(singleton(LDP.IndirectContainer));
        when(mockParentResource.getInteractionModel()).thenReturn(LDP.IndirectContainer);
        when(mockParentResource.getMembershipResource()).thenReturn(of(memberIRI));
        assertAll("Check user can read all resources", checkAllCanRead());
    }

    @Test
    void testCanWrite1() {
        when(mockSession.getAgent()).thenReturn(acoburnIRI);
        assertAll("Check writability for " + acoburnIRI,
                checkCannotWrite(nonexistentIRI),
                checkCannotWrite(resourceIRI),
                checkCannotWrite(childIRI),
                checkCannotWrite(parentIRI),
                checkCannotWrite(rootIRI));
    }

    @Test
    void testCanWrite2() {
        when(mockSession.getAgent()).thenReturn(addisonIRI);
        when(mockResourceService.supportedInteractionModels()).thenReturn(singleton(LDP.Container));
        assertAll("Check writability for " + addisonIRI,
                checkCanWrite(nonexistentIRI),
                checkCanWrite(resourceIRI),
                checkCanWrite(childIRI),
                checkCannotWrite(parentIRI),
                checkCannotWrite(rootIRI));
    }

    @Test
    void testCanWrite2b() {
        when(mockSession.getAgent()).thenReturn(browserIRI);
        when(mockResourceService.supportedInteractionModels()).thenReturn(singleton(LDP.Container));
        assertAll("Check writability for " + addisonIRI,
                checkCanWrite(nonexistentIRI),
                checkCanWrite(resourceIRI),
                checkCanWrite(childIRI),
                checkCannotWrite(parentIRI),
                checkCannotWrite(rootIRI));
    }

    @Test
    void testCanWrite3() {
        when(mockSession.getAgent()).thenReturn(agentIRI);
        assertAll("Check user can write to all resources", checkAllCanWrite());
    }

    @Test
    void testCanWrite4() {
        when(mockSession.getAgent()).thenReturn(agentIRI);
        when(mockParentResource.getInteractionModel()).thenReturn(LDP.DirectContainer);
        when(mockParentResource.getMembershipResource()).thenReturn(of(memberIRI));
        assertAll("Check writability for " + agentIRI, checkCanWrite(memberIRI));
        assertAll("Check user can write to all resources", checkAllCanWrite());
    }

    @Test
    void testCanWrite5() {
        when(mockSession.getAgent()).thenReturn(addisonIRI);
        when(mockParentResource.getInteractionModel()).thenReturn(LDP.IndirectContainer);
        when(mockParentResource.getMembershipResource()).thenReturn(of(memberIRI));
        assertAll("Check writability for " + addisonIRI,
                checkCanWrite(nonexistentIRI),
                checkCanWrite(resourceIRI),
                checkCannotWrite(childIRI),
                checkCannotWrite(parentIRI),
                checkCannotWrite(rootIRI));
    }

    @Test
    void testCanWrite6() {
        final WebAcService testService2 = new WebAcService();
        testService2.resourceService = mockResourceService;
        testService2.defaultAuthResourceLocation = WebAcService.DEFAULT_ACL_LOCATION;
        testService2.initializeRoot = true;
        testService2.initialize();
        when(mockSession.getAgent()).thenReturn(agentIRI);
        when(mockParentResource.getInteractionModel()).thenReturn(LDP.DirectContainer);
        when(mockParentResource.getMembershipResource()).thenReturn(of(memberIRI));
        assertAll("Check writability for " + agentIRI,
                () -> assertTrue(testService2.getAccessModes(memberIRI, mockSession).contains(ACL.Write),
                                 "Cannot write to " + memberIRI),
                () -> assertTrue(testService2.getAccessModes(nonexistentIRI, mockSession).contains(ACL.Write),
                                 "Cannot write to " + nonexistentIRI),
                () -> assertTrue(testService2.getAccessModes(resourceIRI, mockSession).contains(ACL.Write),
                                 "Cannot write to " + resourceIRI),
                () -> assertTrue(testService2.getAccessModes(childIRI, mockSession).contains(ACL.Write),
                                 "Cannot write to " + childIRI),
                () -> assertTrue(testService2.getAccessModes(parentIRI, mockSession).contains(ACL.Write),
                                 "Cannot write to " + parentIRI),
                () -> assertTrue(testService2.getAccessModes(rootIRI, mockSession).contains(ACL.Write),
                                 "Cannot write to " + rootIRI));
    }

    @Test
    void testCanWrite7() {
        final WebAcService testService2 = new WebAcService();
        testService2.resourceService = mockResourceService;
        testService2.defaultAuthResourceLocation = WebAcService.DEFAULT_ACL_LOCATION;
        testService2.initializeRoot = true;
        testService2.initialize();

        when(mockSession.getAgent()).thenReturn(addisonIRI);
        when(mockParentResource.getInteractionModel()).thenReturn(LDP.IndirectContainer);
        when(mockParentResource.getMembershipResource()).thenReturn(of(memberIRI));
        assertAll("Check writability for " + addisonIRI,
                () -> assertTrue(testService2.getAccessModes(nonexistentIRI, mockSession).contains(ACL.Write),
                                 "Cannot write to " + nonexistentIRI),
                () -> assertTrue(testService2.getAccessModes(resourceIRI, mockSession).contains(ACL.Write),
                                 "Cannot write to " + resourceIRI),
                () -> assertTrue(testService2.getAccessModes(childIRI, mockSession).contains(ACL.Write),
                                 "Cannot write to " + childIRI),
                () -> assertFalse(testService2.getAccessModes(parentIRI, mockSession).contains(ACL.Write),
                                 "Cannot write to " + parentIRI),
                () -> assertFalse(testService2.getAccessModes(rootIRI, mockSession).contains(ACL.Write),
                                 "Cannot write to " + rootIRI));
    }

    @Test
    void testCanControl1() {
        when(mockSession.getAgent()).thenReturn(acoburnIRI);
        assertAll("Test controlability for " + acoburnIRI,
                checkCannotWrite(nonexistentIRI),
                checkCannotWrite(resourceIRI),
                checkCannotWrite(childIRI),
                checkCannotWrite(parentIRI),
                checkCannotWrite(rootIRI));
    }

    @Test
    void testCanControl2() {
        when(mockSession.getAgent()).thenReturn(addisonIRI);
        assertAll("Test controlability for " + addisonIRI,
                checkCanControl(nonexistentIRI),
                checkCanControl(resourceIRI),
                checkCanControl(childIRI),
                checkCannotControl(parentIRI), checkCannotControl(rootIRI));
    }

    @Test
    void testCanControl3() {
        when(mockSession.getAgent()).thenReturn(agentIRI);
        assertAll("Test controlability for " + agentIRI,
                checkCanControl(nonexistentIRI),
                checkCanControl(resourceIRI),
                checkCanControl(childIRI),
                checkCannotControl(parentIRI),
                checkCannotControl(rootIRI));
    }

    @Test
    void testCanAppend1() {
        when(mockSession.getAgent()).thenReturn(acoburnIRI);
        assertAll("Test appendability for " + acoburnIRI,
                checkCannotAppend(nonexistentIRI),
                checkCannotAppend(resourceIRI),
                checkCannotAppend(childIRI),
                checkCanAppend(parentIRI),
                checkCanAppend(rootIRI));
    }

    @Test
    void testCanAppend2() {
        when(mockSession.getAgent()).thenReturn(addisonIRI);
        assertAll("Test appendability for " + addisonIRI,
                checkCannotAppend(nonexistentIRI),
                checkCannotAppend(resourceIRI),
                checkCannotAppend(childIRI),
                checkCanAppend(parentIRI),
                checkCanAppend(rootIRI));
    }

    @Test
    void testCanAppend3() {
        when(mockSession.getAgent()).thenReturn(agentIRI);
        assertAll("Test appendability for " + agentIRI,
                checkCannotAppend(nonexistentIRI),
                checkCannotAppend(resourceIRI),
                checkCannotAppend(childIRI),
                checkCannotAppend(parentIRI),
                checkCannotAppend(rootIRI));
    }

    @Test
    void testCanAppend4() {
        when(mockSession.getAgent()).thenReturn(acoburnIRI);
        when(mockParentResource.getInteractionModel()).thenReturn(LDP.IndirectContainer);
        when(mockParentResource.getMembershipResource()).thenReturn(of(memberIRI));
        assertAll("Test appendability for " + acoburnIRI,
                checkCanWrite(memberIRI),
                checkCannotAppend(nonexistentIRI),
                checkCannotAppend(resourceIRI),
                checkCannotAppend(childIRI),
                checkCanAppend(parentIRI),
                checkCanAppend(rootIRI));
    }

    @Test
    void testCanAppend5() {
        when(mockSession.getAgent()).thenReturn(agentIRI);
        when(mockParentResource.getInteractionModel()).thenReturn(LDP.DirectContainer);
        when(mockParentResource.getMembershipResource()).thenReturn(of(memberIRI));
        assertAll("Test appendability for " + agentIRI,
                checkCannotAppend(nonexistentIRI),
                checkCannotAppend(resourceIRI),
                checkCannotAppend(childIRI),
                checkCannotAppend(parentIRI),
                checkCannotAppend(rootIRI));
    }

    @Test
    void testAdmin1() {
        when(mockSession.getAgent()).thenReturn(Trellis.AdministratorAgent);
        assertAll("Test appendability for admin",
                checkCanAppend(nonexistentIRI),
                checkCanAppend(resourceIRI),
                checkCanAppend(childIRI),
                checkCanAppend(parentIRI),
                checkCanAppend(rootIRI),
                checkCanControl(nonexistentIRI),
                checkCanControl(resourceIRI),
                checkCanControl(childIRI),
                checkCanControl(parentIRI),
                checkCanControl(rootIRI));
        assertAll(checkAllCanRead());
        assertAll(checkAllCanWrite());
    }

    @Test
    void testDelegate1() {
        when(mockSession.getAgent()).thenReturn(agentIRI);
        when(mockSession.getDelegatedBy()).thenReturn(of(acoburnIRI));

        assertAll("Test delegated read access 1", checkNoneCanRead());
        assertAll("Test delegated write access 1", checkNoneCanWrite());
    }

    @Test
    void testDelegate2() {
        when(mockSession.getAgent()).thenReturn(acoburnIRI);
        when(mockSession.getDelegatedBy()).thenReturn(of(agentIRI));

        assertAll("Test delegated read access 2", checkNoneCanRead());
        assertAll("Test delegated write access 2", checkNoneCanWrite());
    }

    @Test
    void testDelegate3() {
        when(mockSession.getAgent()).thenReturn(agentIRI);
        when(mockSession.getDelegatedBy()).thenReturn(of(addisonIRI));
        assertAll("Test delegated writabliity for " + agentIRI + " via " + addisonIRI,
                checkCanWrite(resourceIRI),
                checkCanWrite(childIRI),
                checkCannotWrite(parentIRI),
                checkCannotWrite(rootIRI));
        assertAll(checkAllCanRead());
    }

    @Test
    void testInheritance() {
        when(mockRootResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI8, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI8, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.accessTo, rootIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Append)));

        when(mockSession.getAgent()).thenReturn(agentIRI);

        assertAll("Test default ACL writability",
                checkCanWrite(resourceIRI),
                checkCanWrite(childIRI),
                checkCannotWrite(parentIRI),
                checkCannotWrite(rootIRI));
    }

    @Test
    void testNoInheritance() {
        when(mockChildResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Write),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Control),
                Quad.create(PreferAccessControl, authIRI2, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI2, ACL.accessTo, childIRI),

                Quad.create(PreferAccessControl, authIRI3, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI3, ACL.mode, ACL.Write),
                Quad.create(PreferAccessControl, authIRI3, ACL.mode, ACL.Control),
                Quad.create(PreferAccessControl, authIRI3, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI3, ACL.accessTo, childIRI),

                Quad.create(PreferAccessControl, authIRI4, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI4, type, ACL.Authorization)));

        assertAll("Test default ACL writability",
                checkCannotWrite(resourceIRI),
                checkCanWrite(childIRI),
                checkCanWrite(parentIRI),
                checkCanWrite(rootIRI));
    }

    @Test
    void testInheritRoot() {
        when(mockRootResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI8, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI8, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.accessTo, rootIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Append)));

        when(mockChildResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Write),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Control),
                Quad.create(PreferAccessControl, authIRI2, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI2, ACL.accessTo, childIRI)));

        when(mockSession.getAgent()).thenReturn(agentIRI);

        assertAll("Test default ACL writability",
                checkCannotWrite(nonexistentIRI),
                checkCannotWrite(resourceIRI),
                checkCanWrite(childIRI),
                checkCannotWrite(parentIRI),
                checkCannotWrite(rootIRI));
    }

    @Test
    void testFoafAgent() {
        when(mockSession.getAgent()).thenReturn(Trellis.AnonymousAgent);
        when(mockChildResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI1, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI1, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI1, ACL.agentClass, FOAF.Agent.asNode()),
                Quad.create(PreferAccessControl, authIRI1, ACL.accessTo, childIRI),
                Quad.create(PreferAccessControl, authIRI1, ACL.default_, childIRI),

                Quad.create(PreferAccessControl, authIRI3, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI3, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI3, ACL.mode, ACL.Write),
                Quad.create(PreferAccessControl, authIRI3, ACL.agentClass, FOAF.Agent.asNode()),
                Quad.create(PreferAccessControl, authIRI3, ACL.accessTo, childIRI),
                Quad.create(PreferAccessControl, authIRI3, ACL.default_, childIRI)));
        assertAll("Test foaf:Agent writability",
                checkCanWrite(nonexistentIRI),
                checkCanWrite(resourceIRI),
                checkCanWrite(childIRI),
                checkCannotWrite(parentIRI),
                checkCannotWrite(rootIRI));
        assertAll("Test foaf:Agent readability",
                checkCanRead(nonexistentIRI),
                checkCanRead(resourceIRI),
                checkCanRead(childIRI),
                checkCannotRead(parentIRI),
                checkCannotRead(rootIRI));
        assertAll("Test foaf:Agent controlability",
                checkCannotControl(nonexistentIRI),
                checkCannotControl(resourceIRI),
                checkCannotControl(childIRI),
                checkCannotControl(parentIRI),
                checkCannotControl(rootIRI));
        assertAll("Test foaf:Agent appendability",
                checkCannotAppend(nonexistentIRI),
                checkCannotAppend(resourceIRI),
                checkCannotAppend(childIRI),
                checkCannotAppend(parentIRI),
                checkCannotAppend(rootIRI));
    }

    @Test
    void testNotInherited() {
        when(mockParentResource.hasMetadata(PreferAccessControl)).thenReturn(true);
        when(mockParentResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                    Quad.create(PreferAccessControl, authIRI5, type, ACL.Authorization),
                    Quad.create(PreferAccessControl, authIRI5, ACL.accessTo, parentIRI),
                    Quad.create(PreferAccessControl, authIRI5, ACL.agent, agentIRI),
                    Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Read)));

        when(mockRootResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI8, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Write),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI8, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.accessTo, rootIRI)));

        when(mockSession.getAgent()).thenReturn(agentIRI);
        assertAll("Test non-inheritance writability",
                checkCanWrite(resourceIRI),
                checkCanWrite(childIRI),
                checkCannotWrite(parentIRI),
                checkCanWrite(rootIRI));
    }

    @Test
    void testGroup() {
        when(mockSession.getAgent()).thenReturn(acoburnIRI);
        when(mockGroupResource.stream(PreferUserManaged)).thenAnswer(inv -> Stream.of(
                    Quad.create(PreferUserManaged, authIRI1, VCARD4.hasMember.asNode(), acoburnIRI),
                    Quad.create(PreferUserManaged, groupIRI, VCARD4.hasMember.asNode(), addisonIRI),
                    Quad.create(PreferUserManaged, groupIRI, type, VCARD4.Group.asNode()),
                    Quad.create(PreferUserManaged, groupIRI, VCARD4.hasMember.asNode(), acoburnIRI)));

        when(mockChildResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI2, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Write),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Control),
                Quad.create(PreferAccessControl, authIRI2, ACL.agentGroup, groupIRI),
                Quad.create(PreferAccessControl, authIRI2, ACL.accessTo, childIRI),

                Quad.create(PreferAccessControl, authIRI3, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI3, ACL.agentGroup, groupIRI),
                Quad.create(PreferAccessControl, authIRI3, ACL.accessTo, childIRI),
                Quad.create(PreferAccessControl, authIRI3, ACL.default_, childIRI),

                Quad.create(PreferAccessControl, authIRI4, ACL.agentGroup, groupIRI),
                Quad.create(PreferAccessControl, authIRI4, type, ACL.Authorization)));

        when(mockRootResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI5, ACL.accessTo, rootIRI),
                Quad.create(PreferAccessControl, authIRI5, ACL.agent, addisonIRI),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Append),

                Quad.create(PreferAccessControl, authIRI8, ACL.agentGroup, groupIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.accessTo, rootIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Write)));

        assertAll("Test group readability", checkAllCanRead());
    }

    @Test
    void testGroup2() {
        when(mockSession.getAgent()).thenReturn(acoburnIRI);
        when(mockGroupResource.stream(PreferUserManaged)).thenAnswer(inv -> Stream.of(
                    Quad.create(PreferUserManaged, authIRI1, VCARD4.hasMember.asNode(), acoburnIRI),
                    Quad.create(PreferUserManaged, groupIRI2, VCARD4.hasMember.asNode(), addisonIRI),
                    Quad.create(PreferUserManaged, groupIRI2, type, VCARD4.Group.asNode()),
                    Quad.create(PreferUserManaged, groupIRI2, VCARD4.hasMember.asNode(), acoburnIRI)));

        when(mockChildResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI2, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI2, ACL.agentGroup, groupIRI2),
                Quad.create(PreferAccessControl, authIRI2, ACL.accessTo, childIRI),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Write),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Control),

                Quad.create(PreferAccessControl, authIRI3, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI3, ACL.agentGroup, groupIRI2),
                Quad.create(PreferAccessControl, authIRI3, ACL.accessTo, childIRI),
                Quad.create(PreferAccessControl, authIRI3, ACL.default_, childIRI),

                Quad.create(PreferAccessControl, authIRI4, ACL.agentGroup, groupIRI2),
                Quad.create(PreferAccessControl, authIRI4, type, ACL.Authorization)));

        when(mockRootResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI5, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI5, ACL.agent, addisonIRI),
                Quad.create(PreferAccessControl, authIRI5, ACL.accessTo, rootIRI),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Append),

                Quad.create(PreferAccessControl, authIRI8, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI8, ACL.agentGroup, groupIRI2),
                Quad.create(PreferAccessControl, authIRI8, ACL.accessTo, rootIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Write)));
        assertAll("Test group readability", checkAllCanRead());
    }

    @Test
    void testAuthenticatedUser() {
        when(mockRootResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI5, ACL.accessTo, rootIRI),
                Quad.create(PreferAccessControl, authIRI5, ACL.agentClass, ACL.AuthenticatedAgent),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Append)));
        when(mockSession.getAgent()).thenReturn(acoburnIRI);
        assertAll("Test authenticated user access",
                checkCanRead(rootIRI),
                checkCanAppend(rootIRI),
                checkCannotWrite(rootIRI),
                checkCannotControl(rootIRI));
    }

    @Test
    void testUnauthenticatedUser() {
        when(mockRootResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI5, ACL.accessTo, rootIRI),
                Quad.create(PreferAccessControl, authIRI5, ACL.agentClass, ACL.AuthenticatedAgent),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Append)));
        when(mockSession.getAgent()).thenReturn(Trellis.AnonymousAgent);
        assertAll("Test unauthenticated user access",
                checkCannotRead(rootIRI),
                checkCannotWrite(rootIRI),
                checkCannotAppend(rootIRI),
                checkCannotControl(rootIRI));
    }

    @Test
    void testInitializedRootCanWrite1() {
        final WebAcService testService2 = new WebAcService();
        testService2.resourceService = mockResourceService;
        testService2.defaultAuthResourceLocation = WebAcService.DEFAULT_ACL_LOCATION;
        testService2.initializeRoot = true;
        testService2.initialize();

        when(mockSession.getAgent()).thenReturn(acoburnIRI);
        assertAll("Check writability with an initialized root", checkCannotWrite(testService2, nonexistentIRI),
                checkCannotWrite(testService2, resourceIRI),
                checkCannotWrite(testService2, childIRI),
                checkCannotWrite(testService2, parentIRI),
                checkCannotWrite(testService2, rootIRI));
    }

    @Test
    void testInitializedRootCanWrite2() {
        final WebAcService testService2 = new WebAcService();
        testService2.resourceService = mockResourceService;
        testService2.defaultAuthResourceLocation = WebAcService.DEFAULT_ACL_LOCATION;
        testService2.initializeRoot = true;
        testService2.initialize();

        when(mockSession.getAgent()).thenReturn(addisonIRI);
        assertAll("Check writability with an initialized root", checkCanWrite(testService2, nonexistentIRI),
                checkCanWrite(testService2, resourceIRI), checkCanWrite(testService2, childIRI),
                checkCannotWrite(testService2, parentIRI),
                checkCannotWrite(testService2, rootIRI));
    }

    @Test
    void testInitializedRootCanWrite3() {
        final WebAcService testService2 = new WebAcService();
        testService2.resourceService = mockResourceService;
        testService2.initializeRoot = true;
        testService2.defaultAuthResourceLocation = WebAcService.DEFAULT_ACL_LOCATION;
        testService2.initialize();

        when(mockSession.getAgent()).thenReturn(agentIRI);
        when(mockSession.getDelegatedBy()).thenReturn(of(addisonIRI));
        assertAll("Check delegated writability with an initialized root", checkCanWrite(testService2, nonexistentIRI),
                checkCanWrite(testService2, resourceIRI), checkCanWrite(testService2, childIRI),
                checkCannotWrite(testService2, parentIRI),
                checkCannotWrite(testService2, rootIRI));
    }

    @Test
    void testGenerateDefaultRootAclNonExistentResource() {
        final String resource = "org/trellisldp/webac/nonexistentResource.ttl";
        final Node rootAuth = createURI(TRELLIS_DATA_PREFIX + "#auth");
        final DatasetGraph dataset = WebAcService.generateDefaultRootAuthorizationsDataset(resource);
        assertEquals(7L, dataset.stream().count());
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Read));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Write));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Append));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Control));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.default_, rootIRI));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.accessTo, rootIRI));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.agentClass, FOAF.Agent.asNode()));
    }

    @Test
    void testGenerateDefaultRootAclBadResource() {
        final String resource = "badTurtle.ttl";
        final Node rootAuth = createURI(TRELLIS_DATA_PREFIX + "#auth");
        final DatasetGraph dataset = WebAcService.generateDefaultRootAuthorizationsDataset(resource);
        assertEquals(7L, dataset.stream().count());
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Read));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Write));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Append));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Control));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.default_, rootIRI));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.accessTo, rootIRI));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.agentClass, FOAF.Agent.asNode()));
    }

    @Test
    void testGenerateDefaultRootAclCustomExternalResource() {
        final String resource = WebAcServiceTest.class.getResource("/customAcl.ttl").getFile();
        final Node rootAuth = createURI(TRELLIS_DATA_PREFIX + "#auth");
        final DatasetGraph dataset = WebAcService.generateDefaultRootAuthorizationsDataset(resource);
        assertEquals(4L, dataset.stream().count());
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Read));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.default_, rootIRI));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.accessTo, rootIRI));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.agentClass, FOAF.Agent.asNode()));
        assertFalse(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Write));
        assertFalse(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Append));
        assertFalse(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Control));
    }

    @Test
    void testGenerateDefaultRootAclCustomResource() {
        final String resource = "customAcl.ttl";
        final Node rootAuth = createURI(TRELLIS_DATA_PREFIX + "#auth");
        final DatasetGraph dataset = WebAcService.generateDefaultRootAuthorizationsDataset(resource);
        assertEquals(4L, dataset.stream().count());
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Read));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.default_, rootIRI));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.accessTo, rootIRI));
        assertTrue(dataset.contains(PreferAccessControl, rootAuth, ACL.agentClass, FOAF.Agent.asNode()));
        assertFalse(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Write));
        assertFalse(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Append));
        assertFalse(dataset.contains(PreferAccessControl, rootAuth, ACL.mode, ACL.Control));
    }

    @Test
    void testDisconnectedHierarchy() {
        when(mockResourceService.get(parentIRI)).thenAnswer(inv -> MISSING_RESOURCE);
        when(mockChildResource.hasMetadata(PreferAccessControl)).thenReturn(false);
        when(mockResource.hasMetadata(PreferAccessControl)).thenReturn(false);
        when(mockSession.getAgent()).thenReturn(agentIRI);

        assertAll("Test default ACL readability",
                checkCanRead(resourceIRI),
                checkCanRead(childIRI),
                checkCanRead(parentIRI),
                checkCanRead(rootIRI));
    }

    private Stream<Executable> checkAllCanRead() {
        return Stream.of(checkCanRead(nonexistentIRI), checkCanRead(resourceIRI),
                checkCanRead(childIRI), checkCanRead(parentIRI), checkCanRead(rootIRI));
    }

    private Stream<Executable> checkAllCanWrite() {
        return Stream.of(checkCanWrite(memberIRI), checkCanWrite(nonexistentIRI),
                checkCanWrite(resourceIRI), checkCanWrite(childIRI), checkCanWrite(parentIRI),
                checkCanWrite(rootIRI));
    }

    private Stream<Executable> checkNoneCanRead() {
        return Stream.of(checkCannotRead(memberIRI), checkCannotRead(nonexistentIRI),
                checkCannotRead(resourceIRI), checkCannotRead(childIRI),
                checkCannotRead(parentIRI), checkCannotRead(rootIRI));
    }

    private Stream<Executable> checkNoneCanWrite() {
        return Stream.of(checkCannotWrite(nonexistentIRI), checkCannotWrite(resourceIRI),
                checkCannotWrite(childIRI), checkCannotWrite(parentIRI),
                checkCannotWrite(rootIRI));
    }

    private void setUpChildResource() {
        when(mockChildResource.hasMetadata(PreferAccessControl)).thenReturn(true);
        when(mockChildResource.getIdentifier()).thenReturn(childIRI);
        when(mockChildResource.getInteractionModel()).thenReturn(LDP.RDFSource);
        when(mockChildResource.getMembershipResource()).thenReturn(empty());
        when(mockChildResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI1, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI1, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI1, ACL.agent, addisonIRI),
                Quad.create(PreferAccessControl, authIRI1, ACL.default_, childIRI),

                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Write),
                Quad.create(PreferAccessControl, authIRI2, ACL.mode, ACL.Control),
                Quad.create(PreferAccessControl, authIRI2, ACL.agent, addisonIRI),
                Quad.create(PreferAccessControl, authIRI2, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI2, ACL.accessTo, childIRI),
                Quad.create(PreferAccessControl, authIRI2, ACL.default_, childIRI),

                Quad.create(PreferAccessControl, authIRI3, type, PROV.Activity),
                Quad.create(PreferAccessControl, authIRI3, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI3, ACL.mode, ACL.Write),
                Quad.create(PreferAccessControl, authIRI3, ACL.mode, ACL.Control),
                Quad.create(PreferAccessControl, authIRI3, ACL.agent, addisonIRI),
                Quad.create(PreferAccessControl, authIRI3, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI3, ACL.accessTo, childIRI),
                Quad.create(PreferAccessControl, authIRI3, ACL.default_, childIRI),

                Quad.create(PreferAccessControl, authIRI4, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI4, type, ACL.Authorization),

                Quad.create(PreferAccessControl, authIRI7, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI7, ACL.mode, ACL.Write),
                Quad.create(PreferAccessControl, authIRI7, ACL.mode, ACL.Control),
                Quad.create(PreferAccessControl, authIRI7, ACL.agent, browserIRI),
                Quad.create(PreferAccessControl, authIRI7, ACL.accessTo, childIRI),
                Quad.create(PreferAccessControl, authIRI7, ACL.default_, childIRI),
                Quad.create(PreferAccessControl, authIRI7, ACL.origin, createURI("https://example.com"))));
    }

    private void setUpRootResource() {
        when(mockRootResource.hasMetadata(PreferAccessControl)).thenReturn(true);
        when(mockRootResource.getIdentifier()).thenReturn(rootIRI);
        when(mockRootResource.getInteractionModel()).thenReturn(LDP.BasicContainer);
        when(mockRootResource.getMembershipResource()).thenReturn(empty());
        when(mockRootResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI5, ACL.accessTo, rootIRI),
                Quad.create(PreferAccessControl, authIRI5, ACL.agent, addisonIRI),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Append),

                Quad.create(PreferAccessControl, authIRI6, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI6, ACL.agent, acoburnIRI),
                Quad.create(PreferAccessControl, authIRI6, ACL.accessTo, rootIRI),
                Quad.create(PreferAccessControl, authIRI6, ACL.mode, ACL.Append),

                Quad.create(PreferAccessControl, authIRI8, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI8, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.accessTo, rootIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Write)));
    }

    private void setUpMemberResource() {
        when(mockMemberResource.hasMetadata(PreferAccessControl)).thenReturn(true);
        when(mockMemberResource.getIdentifier()).thenReturn(memberIRI);
        when(mockMemberResource.getInteractionModel()).thenReturn(LDP.RDFSource);
        when(mockMemberResource.getMembershipResource()).thenReturn(empty());
        when(mockMemberResource.stream(PreferAccessControl)).thenAnswer(inv -> Stream.of(
                Quad.create(PreferAccessControl, authIRI5, ACL.accessTo, memberIRI),
                Quad.create(PreferAccessControl, authIRI5, ACL.agent, addisonIRI),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI5, ACL.mode, ACL.Append),

                Quad.create(PreferAccessControl, authIRI6, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI6, ACL.agent, acoburnIRI),
                Quad.create(PreferAccessControl, authIRI6, ACL.accessTo, memberIRI),
                Quad.create(PreferAccessControl, authIRI6, ACL.mode, ACL.Write),

                Quad.create(PreferAccessControl, authIRI8, type, ACL.Authorization),
                Quad.create(PreferAccessControl, authIRI8, ACL.agent, agentIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.accessTo, memberIRI),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Read),
                Quad.create(PreferAccessControl, authIRI8, ACL.mode, ACL.Write)));
    }

    private void setUpResourceService() {
        when(mockResourceService.get(nonexistentIRI)).thenAnswer(inv -> MISSING_RESOURCE);
        when(mockResourceService.supportedInteractionModels()).thenReturn(allModels);
        when(mockResourceService.get(resourceIRI)).thenAnswer(inv -> mockResource);
        when(mockResourceService.get(childIRI)).thenAnswer(inv -> mockChildResource);
        when(mockResourceService.get(parentIRI)).thenAnswer(inv -> mockParentResource);
        when(mockResourceService.get(rootIRI)).thenAnswer(inv -> mockRootResource);
        when(mockResourceService.get(groupIRI)).thenAnswer(inv -> mockGroupResource);
        when(mockResourceService.get(memberIRI)).thenAnswer(inv -> mockMemberResource);
    }

    private Executable checkCannotRead(final Node id) {
        return () -> assertFalse(testService.getAccessModes(id, mockSession).contains(ACL.Read),
                mockSession.getAgent() + " can Read from " + id);
    }

    private Executable checkCanRead(final Node id) {
        return () -> assertTrue(testService.getAccessModes(id, mockSession).contains(ACL.Read),
                mockSession.getAgent() + " cannot Read from " + id);
    }

    private Executable checkCannotWrite(final WebAcService svc, final Node id) {
        return () -> assertFalse(svc.getAccessModes(id, mockSession).contains(ACL.Write),
                mockSession.getAgent() + " can Write to " + id);
    }

    private Executable checkCanWrite(final WebAcService svc, final Node id) {
        return () -> assertTrue(svc.getAccessModes(id, mockSession).contains(ACL.Write),
                mockSession.getAgent() + " cannot Write to " + id);
    }

    private Executable checkCannotWrite(final Node id) {
        return () -> assertFalse(testService.getAccessModes(id, mockSession).contains(ACL.Write),
                mockSession.getAgent() + " can Write to " + id);
    }

    private Executable checkCanWrite(final Node id) {
        return () -> assertTrue(testService.getAccessModes(id, mockSession).contains(ACL.Write),
                mockSession.getAgent() + " cannot Write to " + id);
    }

    private Executable checkCannotControl(final Node id) {
        return () -> assertFalse(testService.getAccessModes(id, mockSession).contains(ACL.Control),
                mockSession.getAgent() + " can Control " + id);
    }

    private Executable checkCanControl(final Node id) {
        return () -> assertTrue(testService.getAccessModes(id, mockSession).contains(ACL.Control),
                mockSession.getAgent() + " cannot Control " + id);
    }

    private Executable checkCannotAppend(final Node id) {
        return () -> assertFalse(testService.getAccessModes(id, mockSession).contains(ACL.Append),
                mockSession.getAgent() + " can Append to " + id);
    }

    private Executable checkCanAppend(final Node id) {
        return () -> assertTrue(testService.getAccessModes(id, mockSession).contains(ACL.Append),
                mockSession.getAgent() + " cannot Append to " + id);
    }
}
