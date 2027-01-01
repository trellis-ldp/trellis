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

import static org.trellisldp.http.impl.HttpUtils.isContainer;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;

import org.apache.jena.graph.Node;
import org.trellisldp.api.ContainerMember;
import org.trellisldp.api.ResourceService;

/**
 * Lists a resource and everything that it contains. The members of a container always come before the container.
 *
 * <p>This keeps one page of members in memory for each level, so the size of the subtree does not matter.
 */
class Subtree implements Iterator<Node> {

    private static final int PAGE_SIZE = 100;

    private final ResourceService resourceService;
    private final Deque<Level> levels = new ArrayDeque<>();

    /**
     * Create a list.
     *
     * @param resourceService the resource service
     * @param root the resource at the top of the subtree
     */
    Subtree(final ResourceService resourceService, final Node root) {
        this.resourceService = resourceService;
        levels.push(new Level(root));
    }

    @Override
    public boolean hasNext() {
        return !levels.isEmpty();
    }

    @Override
    public Node next() {
        if (levels.isEmpty()) {
            throw new NoSuchElementException();
        }
        while (levels.element().hasNext()) {
            final ContainerMember member = levels.element().next();
            if (!isContainer(member.interactionModel())) {
                return member.identifier();
            }
            levels.push(new Level(member.identifier()));
        }
        return levels.pop().container;
    }

    /** The members of one container. */
    private class Level implements Iterator<ContainerMember> {
        private final Node container;
        private Iterator<ContainerMember> page;
        private Node last;
        private boolean complete;

        Level(final Node container) {
            this.container = container;
            readPage();
        }

        @Override
        public boolean hasNext() {
            if (!page.hasNext() && !complete) {
                readPage();
            }
            return page.hasNext();
        }

        @Override
        public ContainerMember next() {
            final ContainerMember member = page.next();
            last = member.identifier();
            return member;
        }

        private void readPage() {
            final List<ContainerMember> members = resourceService.getMembers(container, last, PAGE_SIZE);
            complete = members.size() < PAGE_SIZE;
            page = members.iterator();
        }
    }
}
