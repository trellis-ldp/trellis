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

import static java.util.Optional.ofNullable;
import static org.trellisldp.api.TrellisUtils.createIRI;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;

import org.apache.jena.graph.Node;
import org.trellisldp.api.BinaryMetadata;
import org.trellisldp.api.Linkset;
import org.trellisldp.api.TrellisUtils;
import org.trellisldp.vocabulary.LDP;

/**
 * A simple Data POJO.
 */
class ResourceData {

    private long id;
    private long modified;
    private String isPartOf;
    private boolean resourceHasAcl;
    private boolean resourceIsDeleted;
    private Node interactionModel;

    private String membershipResource;
    private String hasMemberRelation;
    private String isMemberOfRelation;
    private String insertedContentRelation;

    private BinaryMetadata binary;
    private String linkset;

    public ResourceData(final ResultSet rs) throws SQLException {
        final String ixnModel = rs.getString("interaction_model");

        this.interactionModel = ixnModel != null ? createIRI(ixnModel) : LDP.Resource;
        this.id = rs.getLong("id");
        this.modified = rs.getLong("modified");
        this.isPartOf = rs.getString("is_part_of");
        this.resourceHasAcl = rs.getBoolean("acl");
        this.resourceIsDeleted = rs.getBoolean("deleted");

        this.membershipResource = rs.getString("ldp_membership_resource");
        this.hasMemberRelation = rs.getString("ldp_has_member_relation");
        this.isMemberOfRelation = rs.getString("ldp_is_member_of_relation");
        this.insertedContentRelation = rs.getString("ldp_inserted_content_relation");

        this.binary = DBUtils.getBinaryMetadata(this.interactionModel, rs.getString("binary_location"),
                rs.getString("binary_format"), rs.getObject("binary_size", Long.class));
        this.linkset = rs.getString("linkset");
    }

    public long getId() {
        return id;
    }

    public Node getInteractionModel() {
        return interactionModel;
    }

    public Instant getModified() {
        if (modified > 0) {
            return Instant.ofEpochMilli(modified);
        }
        return Instant.now();
    }

    public Optional<Node> getIsPartOf() {
        return ofNullable(isPartOf).map(TrellisUtils::createIRI);
    }

    public boolean hasAcl() {
        return resourceHasAcl;
    }

    public boolean isDeleted() {
        return resourceIsDeleted;
    }

    public Optional<Node> getMembershipResource() {
        return ofNullable(membershipResource).map(TrellisUtils::createIRI);
    }

    public Optional<Node> getHasMemberRelation() {
        return ofNullable(hasMemberRelation).map(TrellisUtils::createIRI);
    }

    public Optional<Node> getIsMemberOfRelation() {
        return ofNullable(isMemberOfRelation).map(TrellisUtils::createIRI);
    }

    public Optional<Node> getInsertedContentRelation() {
        return ofNullable(insertedContentRelation).map(TrellisUtils::createIRI);
    }

    public Optional<BinaryMetadata> getBinaryMetadata() {
        return ofNullable(binary);
    }

    public Optional<Linkset> getLinkset() {
        return ofNullable(linkset).map(Linkset::fromJson);
    }

}
